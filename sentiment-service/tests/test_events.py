from app.events import handle_customer_event


class RecordingProducer:
    def __init__(self) -> None:
        self.messages = []

    def publish(self, topic, key, event) -> None:
        self.messages.append((topic, key, event))


def test_prediction_request_emits_a_stable_sentiment_event() -> None:
    producer = RecordingProducer()
    event = {
        "eventId": "source-event",
        "type": "PREDICTION_REQUESTED",
        "payload": {
            "customerId": 42,
            "lastComment": "Merci, service parfait",
            "complaints30d": 0,
        },
    }

    handle_customer_event(event, producer)
    handle_customer_event(event, producer)

    assert len(producer.messages) == 2
    topic, key, result = producer.messages[0]
    assert topic == "prediction-events"
    assert key == "42"
    assert result["eventId"] == producer.messages[1][2]["eventId"]
    assert result["type"] == "SENTIMENT_ANALYZED"
    assert result["payload"]["sentiment"]["label"] == "positive"
    assert "lastComment" not in result["payload"]
    assert result["payload"]["complaintText"] == "Merci, service parfait"


def test_unrelated_customer_events_are_ignored() -> None:
    producer = RecordingProducer()

    handle_customer_event({"type": "CUSTOMER_CREATED", "payload": {}}, producer)

    assert producer.messages == []
