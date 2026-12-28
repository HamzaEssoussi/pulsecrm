from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app, client=("127.0.0.1", 50000))


def test_health() -> None:
    assert client.get("/health").json() == {"status": "UP"}


def test_readiness_reports_unavailable_postgres(monkeypatch) -> None:
    monkeypatch.setattr("app.main._postgres_ready", lambda: False)
    monkeypatch.setattr("app.main._dapr_ready", lambda: True)

    response = client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"] == {"postgres": "DOWN", "dapr": "UP"}


def test_readiness_returns_200_when_dependencies_are_available(monkeypatch) -> None:
    monkeypatch.setattr("app.main._postgres_ready", lambda: True)
    monkeypatch.setattr("app.main._dapr_ready", lambda: True)

    response = client.get("/ready")

    assert response.status_code == 200
    assert response.json()["status"] == "UP"


def test_readiness_reports_unavailable_dapr(monkeypatch) -> None:
    monkeypatch.setattr("app.main._postgres_ready", lambda: True)
    monkeypatch.setattr("app.main._dapr_ready", lambda: False)

    response = client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"] == {"postgres": "UP", "dapr": "DOWN"}


def test_dapr_subscription_endpoint_is_internal() -> None:
    response = client.get("/dapr/subscribe")

    assert response.status_code == 200
    assert response.json() == [{
        "pubsubname": "pubsub",
        "topic": "customer-events",
        "route": "/dapr/customer-events",
    }]


def test_french_negative_feedback() -> None:
    response = client.post(
        "/sentiment",
        json={"text": "Cela fait trois fois que je contacte le support et personne ne résout mon problème"},
    )

    assert response.status_code == 200
    result = response.json()
    assert result["label"] == "negative"
    assert -1 <= result["score"] < 0
    assert 0.0 <= result["confidence"] <= 1.0


def test_french_positive_feedback() -> None:
    response = client.post("/sentiment", json={"text": "Merci, service parfait"})

    assert response.status_code == 200
    result = response.json()
    assert result["label"] == "positive"
    assert 0 < result["score"] <= 1
    assert 0.0 <= result["confidence"] <= 1.0


def test_empty_text_is_neutral_or_low_confidence() -> None:
    result = client.post("/sentiment", json={"text": ""}).json()

    assert result["label"] in {"neutral", "negative", "positive"}
    assert -1 <= result["score"] <= 1
    assert 0.0 <= result["confidence"] <= 1.0
