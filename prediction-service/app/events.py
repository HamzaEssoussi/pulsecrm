from datetime import datetime, timezone
from typing import Any
from uuid import NAMESPACE_URL, uuid5

from .kafka import EventProducer
from .fallback import ResilientPredictor
from .groq_client import GroqPredictor
from .risk import adjust_for_negative_sentiment


def handle_sentiment_event(
    event: dict[str, Any],
    producer: EventProducer,
    predictor: GroqPredictor | None = None,
) -> None:
    if event.get("type") != "SENTIMENT_ANALYZED":
        return

    data = event["payload"]
    sentiment = data["sentiment"]
    customer_profile = {
        "customerId": int(data["customerId"]),
        "plan": data.get("plan"),
        "complaints30d": int(data.get("complaints30d", 0)),
        "usageDropPct": float(data.get("usageDropPct", 0)),
        "unpaidInvoices": int(data.get("unpaidInvoices", 0)),
        "ignoredOffers": int(data.get("ignoredOffers", 0)),
        "tenureMonths": data.get("tenureMonths"),
        "monthlyCharges": data.get("monthlyCharges"),
        "contractType": data.get("contractType"),
    }
    assessment = (predictor or ResilientPredictor(GroqPredictor())).predict(
        customer_profile,
        str(data.get("complaintText", "")),
        sentiment,
    )
    previous_score = data.get("previousScore")
    # Texte vide ou incompréhensible : il ne doit pas modifier le score.
    ignored = assessment.source == "groq" and assessment.claim_type == "AUCUNE"
    if ignored:
        sentiment = {"label": "neutral", "score": 0.0, "confidence": 0.0}
    score, sentiment_bonus = adjust_for_negative_sentiment(
        assessment.score,
        int(previous_score) if previous_score is not None else None,
        sentiment,
        assessment.is_negative,
    )
    if ignored and previous_score is not None:
        score = int(previous_score)
    reasons = list(assessment.reasons)
    if not ignored and customer_profile["complaints30d"] and "réclamations récentes" not in reasons:
        reasons.append("réclamations récentes")
    if sentiment.get("label") == "negative" or assessment.is_negative:
        if "sentiment négatif" not in reasons:
            reasons.append("sentiment négatif")
        reasons.append(f"bonus sentiment négatif : +{sentiment_bonus} points")
    if customer_profile["unpaidInvoices"] and "factures impayées" not in reasons:
        reasons.append("factures impayées")
    reasons.append(f"Type de réclamation : {assessment.claim_type}")
    risk_level = "HIGH" if score >= 80 else "MEDIUM" if score >= 50 else "LOW"
    output_payload = {
        "customerId": int(data["customerId"]),
        "customerName": data.get("customerName"),
        "agentName": data.get("agentName"),
        "agentEmail": data.get("agentEmail"),
        "score": score,
        "sentimentBonus": sentiment_bonus,
        "level": risk_level,
        "riskLevel": risk_level,
        "claimType": assessment.claim_type,
        "isNegative": assessment.is_negative,
        "recommendedOffer": assessment.recommended_offer or None,
        "reasons": reasons,
        "modelUsed": assessment.source == "groq",
        "source": assessment.source,
        "modelProbability": assessment.model_probability,
        "sentiment": sentiment,
        "signals": customer_profile,
    }
    output = {
        "eventId": str(uuid5(NAMESPACE_URL, f"{event['eventId']}:CHURN_SCORE_UPDATED")),
        "type": "CHURN_SCORE_UPDATED",
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "payload": output_payload,
    }
    producer.publish("prediction-events", str(data["customerId"]), output)