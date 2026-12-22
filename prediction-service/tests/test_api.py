from fastapi.testclient import TestClient

from app.main import app
from app.groq_client import GroqAssessment

client = TestClient(app)


class FakePredictor:
    model = "test-groq-model"
    configured = True
    fallback_model_loaded = True

    def __init__(self) -> None:
        self.call = None

    def predict(self, customer, complaint_text, sentiment=None):
        self.call = (customer, complaint_text, sentiment)
        return GroqAssessment(
            score=91,
            claim_type="FACTURATION",
            is_negative=True,
            reasons=["Facturation incorrecte"],
            recommended_offer="Proposer un examen prioritaire de la facture.",
        )


def test_health_and_model_info_report_groq_configuration(monkeypatch):
    predictor = FakePredictor()
    monkeypatch.setattr("app.main.groq_predictor", predictor)

    assert client.get("/health").json() == {"status": "UP", "groq_configured": True}
    assert client.get("/model/info").json() == {
        "provider": "Groq",
        "model": "test-groq-model",
        "configured": True,
        "fallback_provider": "Telco Logistic Regression + scoring rules",
        "fallback_model_loaded": True,
    }

    monkeypatch.setattr("app.main._postgres_ready", lambda: False)
    monkeypatch.setattr("app.main._kafka_ready", lambda: True)
    response = client.get("/ready")
    assert response.status_code == 503
    assert response.json()["checks"] == {"postgres": "DOWN", "kafka": "UP"}


def test_readiness_returns_200_when_dependencies_are_available(monkeypatch):
    monkeypatch.setattr("app.main._postgres_ready", lambda: True)
    monkeypatch.setattr("app.main._kafka_ready", lambda: True)

    response = client.get("/ready")

    assert response.status_code == 200
    assert response.json()["status"] == "UP"


def test_readiness_reports_unavailable_kafka(monkeypatch):
    monkeypatch.setattr("app.main._postgres_ready", lambda: True)
    monkeypatch.setattr("app.main._kafka_ready", lambda: False)

    response = client.get("/ready")

    assert response.status_code == 503
    assert response.json()["checks"] == {"postgres": "UP", "kafka": "DOWN"}


def test_predict_uses_customer_data_and_returns_claim_type_and_offer(monkeypatch):
    predictor = FakePredictor()
    monkeypatch.setattr("app.main.groq_predictor", predictor)
    response = client.post(
        "/predict",
        json={
            "customer_id": 52,
            "previous_score": 50,
            "plan": "Premium",
            "complaints_30d": 3,
            "usage_drop_pct": 45,
            "unpaid_invoices": 1,
            "tenure_months": 8,
            "monthly_charges": 95,
            "contract_type": "Month-to-month",
            "last_comment": "Ma facture est encore incorrecte et personne ne m'aide.",
            "sentiment": {"label": "negative", "score": -0.8, "confidence": 0.9},
        },
    )

    assert response.status_code == 200
    result = response.json()
    assert result["score"] == 91
    assert result["sentiment_bonus"] == 16
    assert result["level"] == "HIGH"
    assert result["claim_type"] == "FACTURATION"
    assert result["recommended_offer"].startswith("Proposer")
    assert predictor.call[0]["plan"] == "Premium"
    assert predictor.call[0]["monthlyCharges"] == 95
    assert predictor.call[1].startswith("Ma facture")
    assert predictor.call[2]["label"] == "negative"


def test_missing_groq_key_falls_back_to_rules(monkeypatch):
    from app.fallback import ResilientPredictor
    from app.groq_client import GroqPredictor

    monkeypatch.setattr("app.main.groq_predictor", ResilientPredictor(GroqPredictor(api_key="")))
    response = client.post("/predict", json={"last_comment": "Problème de facturation"})

    assert response.status_code == 200
    result = response.json()
    assert result["source"] == "rules"
    assert result["model_used"] is False
    assert result["claim_type"] == "FACTURATION"
    assert 0 <= result["score"] <= 100
    assert any("GroqPredictionError" in reason for reason in result["reasons"])