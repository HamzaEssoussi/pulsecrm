import json
from contextlib import nullcontext

from app import dapr


class FakeResponse:
    status = 204


def test_publish_preserves_event_body_and_kafka_partition_key(monkeypatch) -> None:
    requests = []

    def fake_urlopen(request, timeout):
        requests.append((request, timeout))
        return nullcontext(FakeResponse())

    monkeypatch.setattr(dapr, "urlopen", fake_urlopen)
    event = {"eventId": "event-1", "type": "SENTIMENT_ANALYZED"}

    dapr.DaprPublisher().publish("prediction-events", "42", event)

    request, timeout = requests[0]
    assert request.full_url == (
        "http://127.0.0.1:3500/v1.0/publish/pubsub/prediction-events"
        "?metadata.partitionKey=42"
    )
    assert json.loads(request.data) == event
    assert timeout == 10
