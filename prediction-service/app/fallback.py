import logging
import unicodedata
from typing import Any

from .groq_client import GroqAssessment, GroqPredictionError, GroqPredictor
from .model import churn_probability, load_model
from .scoring import compute_churn_score

logger = logging.getLogger(__name__)

CLAIM_KEYWORDS: list[tuple[str, tuple[str, ...]]] = [
    ("FACTURATION", ("factur", "paiement", "prelevement", "rembours", "tarif", "montant")),
    ("CONNEXION_RESEAU", ("reseau", "connexion", "internet", "panne", "coupure", "debit", "lent", "signal")),
    ("SUPPORT_CLIENT", ("support", "service client", "conseiller", "injoignable", "personne ne", "joindre", "repond")),
    ("ABONNEMENT", ("abonnement", "resili", "annul", "contrat")),
    ("OFFRE_COMMERCIALE", ("offre", "promo", "remise", "reduction")),
    ("QUALITE_SERVICE", ("service", "qualite", "mauvais", "nul", "decu", "inacceptable")),
]
NEGATIVE_KEYWORDS = (
    "probleme", "mauvais", "nul", "lent", "panne", "inacceptable", "decu", "mecontent", "resili",
    "annul", "partir", "jamais", "erreur", "arnaque", "colere", "marre", "injoignable", "rembours",
    "personne", "toujours le meme",
)
SUGGESTED_ACTIONS = {
    "FACTURATION": "Vérifier la facture avec le client et proposer un geste commercial après validation du responsable.",
    "CONNEXION_RESEAU": "Ouvrir un ticket technique prioritaire et rappeler le client avec un suivi de l'intervention.",
    "SUPPORT_CLIENT": "Faire rappeler le client par un conseiller senior pour résoudre le dossier en une seule fois.",
    "ABONNEMENT": "Contacter le client pour comprendre son besoin et étudier une adaptation de son abonnement.",
    "OFFRE_COMMERCIALE": "Présenter au client une offre adaptée à son usage après validation du responsable.",
    "QUALITE_SERVICE": "Appeler le client, recueillir ses attentes et proposer un plan d'amélioration.",
    "AUTRE": "Contacter le client pour comprendre son mécontentement et proposer une solution adaptée.",
}


def _normalize(text: str) -> str:
    decomposed = unicodedata.normalize("NFKD", text.lower())
    return "".join(char for char in decomposed if not unicodedata.combining(char))


def classify_claim(text: str) -> str:
    normalized = _normalize(text or "")
    if not normalized.strip():
        return "AUCUNE"
    for claim_type, keywords in CLAIM_KEYWORDS:
        if any(keyword in normalized for keyword in keywords):
            return claim_type
    return "AUTRE"


def _number(value: Any, default: float = 0.0) -> float:
    try:
        return float(value) if value is not None else default
    except (TypeError, ValueError):
        return default


class TelcoFallbackPredictor:
    """Reproduit le scoring Telco et les règles historiques quand Groq échoue."""

    configured = True
    model = "telco-logistic-regression-1.0.0"

    @property
    def model_loaded(self) -> bool:
        return load_model() is not None

    def predict(
        self,
        customer: dict[str, Any],
        complaint_text: str,
        sentiment: dict[str, Any] | None = None,
        fallback_error: str | None = None,
    ) -> GroqAssessment:
        probability = None
        tenure = customer.get("tenureMonths")
        monthly_charges = customer.get("monthlyCharges")
        contract_type = customer.get("contractType")
        if tenure is not None and monthly_charges is not None and contract_type:
            probability = churn_probability(
                float(tenure),
                float(monthly_charges),
                str(contract_type),
            )

        result = compute_churn_score(
            int(_number(customer.get("complaints30d"))),
            _number(customer.get("usageDropPct")),
            int(_number(customer.get("unpaidInvoices"))),
            int(_number(customer.get("ignoredOffers"))),
            _number((sentiment or {}).get("score")),
            probability,
        )
        text = complaint_text or ""
        sentiment_label = (sentiment or {}).get("label")
        negative = sentiment_label == "negative" or any(word in _normalize(text) for word in NEGATIVE_KEYWORDS)
        reasons = list(result["reasons"][:3])
        reasons.append(
            f"Repli Telco après erreur Groq : {fallback_error}"
            if fallback_error
            else "Prédiction Telco de repli"
        )
        claim_type = classify_claim(text)
        offer = SUGGESTED_ACTIONS.get(claim_type, SUGGESTED_ACTIONS["AUTRE"]) if negative else ""

        return GroqAssessment(
            score=result["score"],
            claim_type=claim_type,
            is_negative=negative,
            reasons=reasons[:4],
            recommended_offer=offer,
            source="telco" if result["model_probability"] is not None else "rules",
            model_probability=result["model_probability"],
        )


class ResilientPredictor:
    """Use Groq first and explicitly report the Telco fallback on any Groq failure."""

    def __init__(
        self,
        primary: GroqPredictor | None = None,
        fallback: TelcoFallbackPredictor | None = None,
    ) -> None:
        self.primary = primary or GroqPredictor()
        self.fallback = fallback or TelcoFallbackPredictor()

    @property
    def configured(self) -> bool:
        return self.primary.configured

    @property
    def model(self) -> str:
        return self.primary.model

    @property
    def fallback_model_loaded(self) -> bool:
        return self.fallback.model_loaded

    def predict(
        self,
        customer: dict[str, Any],
        complaint_text: str,
        sentiment: dict[str, Any] | None = None,
    ) -> GroqAssessment:
        try:
            return self.primary.predict(customer, complaint_text, sentiment)
        except Exception as error:
            logger.exception("Groq prediction failed; applying Telco fallback")
            fallback_error = (
                f"{type(error).__name__} (HTTP {error.status_code}): {error}"
                if isinstance(error, GroqPredictionError)
                else type(error).__name__
            )
            return self.fallback.predict(customer, complaint_text, sentiment, fallback_error)
