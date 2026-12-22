import json

import pytest

from app.groq_client import GroqPredictionError, GroqPredictor


class FakeResponse:
    def __init__(self, content: dict[str, object]) -> None:
        self.content = content

    def raise_for_status(self) -> None:
        return None

    def json(self) -> dict[str, object]:
        return {"choices": [{"message": {"content": json.dumps(self.content)}}]}


def test_groq_request_contains_client_and_complaint_data(monkeypatch) -> None:
    captured = {}
    response_data = {
        "score": 87,
        "claim_type": "CONNEXION_RESEAU",
        "is_negative": True,
        "reasons": ["Coupures répétées"],
        "recommended_offer": "Proposer une vérification prioritaire de la ligne.",
    }

    def fake_post(url, **kwargs):
        captured.update({"url": url, **kwargs})
        return FakeResponse(response_data)

    monkeypatch.setattr("app.groq_client.httpx.post", fake_post)
    predictor = GroqPredictor(api_key="test-key", model="test-model")

    result = predictor.predict(
        {"plan": "Premium", "usageDropPct": 45},
        "Ma connexion coupe tous les soirs.",
        {"label": "negative", "score": -0.8, "confidence": 0.9},
    )

    request_data = json.loads(captured["json"]["messages"][1]["content"])
    assert captured["url"] == "https://api.groq.com/openai/v1/chat/completions"
    assert captured["headers"]["Authorization"] == "Bearer test-key"
    assert captured["json"]["model"] == "test-model"
    assert request_data["client"]["plan"] == "Premium"
    assert request_data["complaint"] == "Ma connexion coupe tous les soirs."
    assert result.claim_type == "CONNEXION_RESEAU"
    assert result.score == 87


def test_groq_api_url_can_be_configured_with_environment(monkeypatch) -> None:
    captured = {}
    monkeypatch.setenv("GROQ_API_URL", "https://groq.example.test/chat")

    def fake_post(url, **_kwargs):
        captured["url"] = url
        return FakeResponse({
            "score": 12,
            "claim_type": "AUCUNE",
            "is_negative": False,
            "reasons": ["Aucun signal négatif"],
            "recommended_offer": "",
        })

    monkeypatch.setattr("app.groq_client.httpx.post", fake_post)

    GroqPredictor(api_key="test-key").predict({}, "")

    assert captured["url"] == "https://groq.example.test/chat"


def test_groq_does_not_send_an_offer_for_a_non_negative_claim(monkeypatch) -> None:
    response_data = {
        "score": 12,
        "claim_type": "AUCUNE",
        "is_negative": False,
        "reasons": ["Aucun signal négatif"],
        "recommended_offer": "Une remise non demandée.",
    }
    monkeypatch.setattr("app.groq_client.httpx.post", lambda *_args, **_kwargs: FakeResponse(response_data))

    result = GroqPredictor(api_key="test-key").predict({"plan": "Standard"}, "")

    assert result.recommended_offer == ""


def test_missing_key_fails_explicitly_without_a_local_fallback() -> None:
    with pytest.raises(GroqPredictionError, match="GROQ_API_KEY"):
        GroqPredictor(api_key="").predict({}, "")


def test_negative_claim_without_offer_is_rejected(monkeypatch) -> None:
    response_data = {
        "score": 84,
        "claim_type": "FACTURATION",
        "is_negative": True,
        "reasons": ["Facture contestée"],
        "recommended_offer": "",
    }
    monkeypatch.setattr("app.groq_client.httpx.post", lambda *_args, **_kwargs: FakeResponse(response_data))

    with pytest.raises(GroqPredictionError, match="without a recommended offer"):
        GroqPredictor(api_key="test-key").predict({}, "Ma facture est erronée.")
