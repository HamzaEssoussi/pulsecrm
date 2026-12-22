from app.fallback import ResilientPredictor, TelcoFallbackPredictor, classify_claim
from app.groq_client import GroqAssessment, GroqPredictionError


class FailingPrimary:
    configured = True
    model = "fail-model"

    def __init__(self, error: Exception) -> None:
        self.error = error

    def predict(self, customer, complaint_text, sentiment=None):
        raise self.error


class WorkingPrimary:
    configured = True
    model = "ok-model"

    def predict(self, customer, complaint_text, sentiment=None):
        return GroqAssessment(score=70, claim_type="AUTRE", is_negative=False, reasons=["ok"], recommended_offer="")


def test_classify_claim_by_keywords():
    assert classify_claim("") == "AUCUNE"
    assert classify_claim("Ma facture est fausse") == "FACTURATION"
    assert classify_claim("La connexion internet coupe sans arrêt") == "CONNEXION_RESEAU"
    assert classify_claim("mauvais service") == "QUALITE_SERVICE"
    assert classify_claim("bonjour") == "AUTRE"


def test_telco_fallback_uses_legacy_model_and_scoring(monkeypatch):
    monkeypatch.setattr("app.fallback.churn_probability", lambda tenure, charges, contract: 0.2)
    result = TelcoFallbackPredictor().predict(
        {
            "complaints30d": 1,
            "usageDropPct": 20,
            "unpaidInvoices": 1,
            "ignoredOffers": 1,
            "tenureMonths": 8,
            "monthlyCharges": 95,
            "contractType": "Month-to-month",
        },
        "Ma facture est encore incorrecte",
        {"label": "negative", "score": -0.5, "confidence": 0.9},
        "GroqPredictionError: HTTP 429",
    )

    # Legacy rule signals total 42; combined with a 0.2 Telco probability this yields 54.
    assert result.score == 54
    assert result.source == "telco"
    assert result.model_probability == 0.2
    assert result.claim_type == "FACTURATION"
    assert result.is_negative and result.recommended_offer
    assert any("HTTP 429" in reason for reason in result.reasons)


def test_falls_back_to_legacy_rules_if_telco_model_is_unavailable(monkeypatch):
    monkeypatch.setattr("app.fallback.churn_probability", lambda tenure, charges, contract: None)
    result = TelcoFallbackPredictor().predict(
        {"complaints30d": 2, "tenureMonths": 8, "monthlyCharges": 95, "contractType": "One year"},
        "",
    )
    assert result.score == 30
    assert result.source == "rules"
    assert result.model_probability is None


def test_falls_back_when_groq_fails_and_surfaces_the_error(monkeypatch):
    monkeypatch.setattr("app.fallback.churn_probability", lambda tenure, charges, contract: 0.4)
    customer = {"tenureMonths": 8, "monthlyCharges": 95, "contractType": "One year"}
    for error in (
        GroqPredictionError("quota", 429),
        GroqPredictionError("no key"),
        RuntimeError("unexpected failure"),
    ):
        result = ResilientPredictor(FailingPrimary(error)).predict(customer, "problème facture")
        assert result.source == "telco"
        assert result.model_probability == 0.4
        assert any(type(error).__name__ in reason for reason in result.reasons)


def test_uses_groq_when_available():
    result = ResilientPredictor(WorkingPrimary()).predict({}, "texte", None)
    assert result.source == "groq" and result.score == 70
