import logging
from functools import lru_cache
from pathlib import Path
from typing import Any

import joblib

logger = logging.getLogger(__name__)
MODEL_PATH = Path(__file__).resolve().parent.parent / "models" / "churn_model.joblib"


@lru_cache(maxsize=1)
def load_model() -> Any | None:
    try:
        return joblib.load(MODEL_PATH)
    except FileNotFoundError:
        logger.warning("Churn model not found at %s; rule-based scoring will be used", MODEL_PATH)
        return None


def churn_probability(tenure_months: float, monthly_charges: float, contract_type: str) -> float | None:
    model = load_model()
    if model is None:
        return None
    return float(
        model.predict_proba(
            [
                {
                    "tenure_months": tenure_months,
                    "monthly_charges": monthly_charges,
                    "contract_type": contract_type,
                }
            ]
        )[0][1]
    )
