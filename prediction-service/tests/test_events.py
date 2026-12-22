from app.events import handle_sentiment_event
from app.groq_client import GroqAssessment


class RecordingProducer:
    def __init__(self) -> None:
        self.messages = []

    def publish(self, topic, key, event) -> None:
        self.messages.append((topic, key, event))


class FakePredictor:
    def __init__(self) -> None:
        self.call = None

    def predict(self, customer, complaint_text, sentiment=None):
        self.call = (customer, complaint_text, sentiment)
        return GroqAssessment(
            score=91,
            claim_type="FACTURATION",
            is_negative=True,
            reasons=["Facture contestée"],
            recommended_offer="Faire vérifier la facture en priorité.",
        )


def test_sentiment_event_emits_groq_assessment_idempotently() -> None:
    producer = RecordingProducer()
    predictor = FakePredictor()
    event = {
        "eventId": "sentiment-event",
        "type": "SENTIMENT_ANALYZED",
        "payload": {
            "customerId": 52,
            "previousScore": 50,
            "plan": "Premium",
            "complaints30d": 3,
            "usageDropPct": 60,
            "unpaidInvoices": 1,
            "ignoredOffers": 0,
            "tenureMonths": 4,
            "monthlyCharges": 95,
            "contractType": "Month-to-month",
            "complaintText": "Ma facture est fausse.",
            "sentiment": {"label": "negative", "score": -0.9, "confidence": 0.9},
        },
    }

    handle_sentiment_event(event, producer, predictor)
    handle_sentiment_event(event, producer, predictor)

    assert len(producer.messages) == 2
    topic, key, result = producer.messages[0]
    assert topic == "prediction-events"
    assert key == "52"
    assert result["eventId"] == producer.messages[1][2]["eventId"]
    assert result["type"] == "CHURN_SCORE_UPDATED"
    assert result["payload"]["score"] == 91
    assert result["payload"]["sentimentBonus"] == 18
    assert result["payload"]["claimType"] == "FACTURATION"
    assert result["payload"]["isNegative"] is True
    assert result["payload"]["recommendedOffer"].startswith("Faire vérifier")
    assert "Type de réclamation : FACTURATION" in result["payload"]["reasons"]
    assert "bonus sentiment négatif : +18 points" in result["payload"]["reasons"]
    assert predictor.call[0]["plan"] == "Premium"
    assert predictor.call[1] == "Ma facture est fausse."


def test_unrelated_event_is_ignored() -> None:
    producer = RecordingProducer()

    handle_sentiment_event({"type": "CUSTOMER_CREATED", "payload": {}}, producer)

    assert producer.messages == []


def test_telco_fallback_source_and_probability_are_published() -> None:
    producer = RecordingProducer()

    class TelcoPredictor:
        def predict(self, customer, complaint_text, sentiment=None):
            return GroqAssessment(
                score=68,
                claim_type="AUTRE",
                is_negative=False,
                reasons=["Profil d'abonnement"],
                recommended_offer="",
                source="telco",
                model_probability=0.37,
            )

    handle_sentiment_event(
        {
            "eventId": "telco-fallback",
            "type": "SENTIMENT_ANALYZED",
            "payload": {
                "customerId": 52,
                "sentiment": {"label": "neutral", "score": 0.1, "confidence": 0.9},
                "complaintText": "Question sur mon compte",
            },
        },
        producer,
        TelcoPredictor(),
    )

    payload = producer.messages[0][2]["payload"]
    assert payload["source"] == "telco"
    assert payload["modelUsed"] is False
    assert payload["modelProbability"] == 0.37
