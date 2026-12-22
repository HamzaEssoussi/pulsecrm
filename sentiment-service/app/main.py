import os
import socket
from contextlib import asynccontextmanager

from confluent_kafka import KafkaException
from confluent_kafka.admin import AdminClient
from fastapi import FastAPI
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from .events import handle_customer_event
from .kafka import EventConsumer, EventProducer
from .model import analyze_sentiment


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
                "customer-events",
                "sentiment-service",
                lambda event: handle_customer_event(event, producer),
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


app = FastAPI(title="PulseCRM Sentiment Service", version="0.1.0", lifespan=lifespan)


class SentimentRequest(BaseModel):
    text: str = Field("", max_length=4000)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "UP"}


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


@app.post("/sentiment")
def sentiment(request: SentimentRequest) -> dict[str, float | str]:
    return analyze_sentiment(request.text)
