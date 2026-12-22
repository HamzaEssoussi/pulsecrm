from datetime import datetime, timezone
from typing import Any
from uuid import NAMESPACE_URL, uuid5

from .kafka import EventProducer
from .model import analyze_sentiment


def handle_customer_event(event: dict[str, Any], producer: EventProducer) -> None:
    if event.get("type") != "PREDICTION_REQUESTED":
        return

    payload = event["payload"]
    sentiment = analyze_sentiment(str(payload.get("lastComment", "")))
    enriched_payload = {key: value for key, value in payload.items() if key != "lastComment"}
    enriched_payload["complaintText"] = str(payload.get("lastComment", ""))
    enriched_payload["sentiment"] = sentiment
    output = {
        "eventId": str(uuid5(NAMESPACE_URL, f"{event['eventId']}:SENTIMENT_ANALYZED")),
        "type": "SENTIMENT_ANALYZED",
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "payload": enriched_payload,
    }
    producer.publish("prediction-events", str(payload["customerId"]), output)
