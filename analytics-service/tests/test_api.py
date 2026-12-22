import os
from datetime import datetime, timezone
from uuid import uuid4

os.environ["DATABASE_URL"] = "sqlite://"

from fastapi.testclient import TestClient

from app.database import Base, SessionLocal, engine
from app.main import _consume_envelope, app
from app.models import AnalyticsEvent
from sqlalchemy import select

Base.metadata.create_all(bind=engine)
client = TestClient(app)


def publish(event_type: str, **fields: object) -> None:
    body = {
        "eventId": str(uuid4()),
        "eventType": event_type,
        "occurredAt": datetime.now(timezone.utc).isoformat(),
        **fields,
    }
    response = client.post("/api/events", json=body)
    assert response.status_code == 202


def test_stats_aggregate_customers_interactions_and_task_lifecycle() -> None:
    publish("CUSTOMER_CREATED", customerId=41, customerName="Client A", agentName="Agent A")
    publish("CHURN_SCORE_UPDATED", customerId=41, customerName="Client A", agentName="Agent A",
            score=91, riskLevel="HIGH")
    publish("COMPLAINT_CREATED", customerId=41)
    publish("TASK_CREATED", customerId=41, taskId=101, agentName="Agent A", score=91, status="OPEN")
    publish("TASK_STATUS_UPDATED", customerId=41, taskId=101, agentName="Agent A", score=91, status="DONE")

    overview = client.get("/stats/overview").json()
    retention = client.get("/stats/retention").json()
    agents = client.get("/stats/agents").json()

    assert overview["total_customers"] == 1
    assert overview["customers_at_risk"] == 1
    assert overview["risk_distribution"]["HIGH"] == 1
    assert overview["total_interactions"] == 1
    assert overview["active_tasks"] == 0
    assert retention["completed_tasks"] == 1
    assert retention["retention_rate"] == 1.0
    assert agents[0]["agent_name"] == "Agent A"
    assert agents[0]["completed_tasks"] == 1


def test_event_ingestion_is_idempotent() -> None:
    event_id = str(uuid4())
    payload = {
        "eventId": event_id,
        "eventType": "CUSTOMER_CREATED",
        "customerId": 99,
        "occurredAt": datetime.now(timezone.utc).isoformat(),
    }

    first = client.post("/api/events", json=payload)
    second = client.post("/api/events", json=payload)

    assert first.json()["status"] == "accepted"
    assert second.json()["status"] == "duplicate"


def test_kafka_envelope_is_stored_idempotently() -> None:
    event_id = str(uuid4())
    envelope = {
        "eventId": event_id,
        "type": "CHURN_SCORE_UPDATED",
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "payload": {
            "customerId": 105,
            "customerName": "Client Kafka",
            "agentName": "Agent Kafka",
            "score": 88,
            "riskLevel": "HIGH",
        },
    }

    _consume_envelope(envelope)
    _consume_envelope(envelope)

    with SessionLocal() as db:
        stored = db.scalar(select(AnalyticsEvent).where(AnalyticsEvent.event_id == event_id))

    assert stored is not None
    assert stored.event_type == "CHURN_SCORE_UPDATED"
    assert stored.customer_id == 105
    assert stored.risk_level == "HIGH"


def test_health_and_readiness_are_distinct(monkeypatch) -> None:
    monkeypatch.setattr("app.main._database_ready", lambda: False)
    monkeypatch.setattr("app.main._kafka_ready", lambda: True)

    assert client.get("/health").json() == {"status": "UP"}
    response = client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"] == {"postgres": "DOWN", "kafka": "UP"}


def test_readiness_returns_200_when_dependencies_are_available(monkeypatch) -> None:
    monkeypatch.setattr("app.main._database_ready", lambda: True)
    monkeypatch.setattr("app.main._kafka_ready", lambda: True)

    response = client.get("/ready")

    assert response.status_code == 200
    assert response.json()["status"] == "UP"


def test_readiness_reports_unavailable_kafka(monkeypatch) -> None:
    monkeypatch.setattr("app.main._database_ready", lambda: True)
    monkeypatch.setattr("app.main._kafka_ready", lambda: False)

    response = client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"] == {"postgres": "UP", "kafka": "DOWN"}
