import os
import socket
from contextlib import asynccontextmanager
from typing import Literal

from confluent_kafka import KafkaException
from confluent_kafka.admin import AdminClient
from fastapi import FastAPI
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from .events import handle_sentiment_event
from .fallback import ResilientPredictor
from .groq_client import DEFAULT_GROQ_MODEL, GroqPredictor
from .kafka import EventConsumer, EventProducer
from .risk import adjust_for_negative_sentiment

groq_predictor = ResilientPredictor(GroqPredictor())


class SentimentResult(BaseModel):
    label: Literal["negative", "neutral", "positive"]
    score: float = Field(ge=-1, le=1)
    confidence: float = Field(ge=0, le=1)


class PredictRequest(BaseModel):
    customer_id: int | None = Field(None, ge=1)
    previous_score: int | None = Field(None, ge=0, le=100)
    plan: str | None = None
    complaints_30d: int = Field(0, ge=0)
    usage_drop_pct: float = Field(0, ge=0, le=100)
    unpaid_invoices: int = Field(0, ge=0)
    ignored_offers: int = Field(0, ge=0)
    last_comment: str = ""
    sentiment: SentimentResult | None = None
    tenure_months: float | None = Field(None, ge=0)
    monthly_charges: float | None = Field(None, ge=0)
    contract_type: str | None = None


@asynccontextmanager
async def lifespan(_app: FastAPI):
    bootstrap_servers = os.getenv("KAFKA_BOOTSTRAP_SERVERS")
    producer = None
    consumer = None
    try:
        if bootstrap_servers:
            producer = EventProducer(bootstrap_servers)
            consumer = EventConsumer(
                bootstrap_servers,
                "prediction-events",
                "prediction-service",
                lambda event: handle_sentiment_event(event, producer, groq_predictor),
            )
            consumer.start()
        yield
    finally:
        try:
            if consumer is not None:
                consumer.stop()
        finally:
            if producer is not None:
                producer.close()


app = FastAPI(title="PulseCRM Prediction Service", version="0.1.0", lifespan=lifespan)


@app.get("/health")
def health() -> dict[str, str | bool]:
    return {"status": "UP", "groq_configured": groq_predictor.configured}


def _postgres_ready() -> bool:
    try:
        with socket.create_connection(
            (os.getenv("DB_HOST", "localhost"), int(os.getenv("DB_PORT", "5432"))),
            timeout=2,
        ):
            return True
    except OSError:
        return False


def _kafka_ready() -> bool:
    try:
        AdminClient({
            "bootstrap.servers": os.getenv("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"),
            "socket.timeout.ms": 2000,
        }).list_topics(timeout=2)
    except KafkaException:
        return False
    return True


@app.get("/ready")
def ready() -> JSONResponse:
    checks = {
        "postgres": "UP" if _postgres_ready() else "DOWN",
        "kafka": "UP" if _kafka_ready() else "DOWN",
    }
    if "DOWN" in checks.values():
        return JSONResponse(status_code=503, content={"status": "DOWN", "checks": checks})
    return JSONResponse(content={"status": "UP", "checks": checks})


@app.get("/model/info")
@app.get("/model-info")
def model_info() -> dict[str, object]:
    return {
        "provider": "Groq",
        "model": groq_predictor.model or DEFAULT_GROQ_MODEL,
        "configured": groq_predictor.configured,
        "fallback_provider": "Telco Logistic Regression + scoring rules",
        "fallback_model_loaded": groq_predictor.fallback_model_loaded,
    }


@app.post("/predict")
def predict(req: PredictRequest):
    customer = {
        "customerId": req.customer_id,
        "plan": req.plan,
        "complaints30d": req.complaints_30d,
        "usageDropPct": req.usage_drop_pct,
        "unpaidInvoices": req.unpaid_invoices,
        "ignoredOffers": req.ignored_offers,
        "tenureMonths": req.tenure_months,
        "monthlyCharges": req.monthly_charges,
        "contractType": req.contract_type,
    }
    sentiment = req.sentiment.model_dump() if req.sentiment else None
    assessment = groq_predictor.predict(customer, req.last_comment, sentiment)

    ignored = assessment.source == "groq" and assessment.claim_type == "AUCUNE"
    if ignored:
        sentiment = {"label": "neutral", "score": 0.0, "confidence": 0.0}

    score, sentiment_bonus = adjust_for_negative_sentiment(
        assessment.score,
        req.previous_score,
        sentiment,
        assessment.is_negative,
    )
    if ignored and req.previous_score is not None:
        score = req.previous_score
    reasons = list(assessment.reasons)
    reasons.append(f"Type de réclamation : {assessment.claim_type}")
    if sentiment_bonus:
        reasons.append(f"bonus sentiment négatif : +{sentiment_bonus} points")
    risk_level = "HIGH" if score >= 80 else "MEDIUM" if score >= 50 else "LOW"
    return {
        "score": score,
        "sentiment_bonus": sentiment_bonus,
        "level": risk_level,
        "claim_type": assessment.claim_type,
        "is_negative": assessment.is_negative,
        "recommended_offer": assessment.recommended_offer or None,
        "reasons": reasons,
        "model_used": assessment.source == "groq",
        "source": assessment.source,
        "model_probability": assessment.model_probability,
        "sentiment": sentiment,
    }