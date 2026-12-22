import argparse
import csv
import json
import urllib.request
from pathlib import Path
from typing import Any

import joblib
from sklearn.feature_extraction import DictVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, precision_score, recall_score, roc_auc_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline

DATASET_URL = (
    "https://raw.githubusercontent.com/IBM-Labs/"
    "telco-customer-churn-on-icp4d/master/data/Telco-Customer-Churn.csv"
)
BASE_DIR = Path(__file__).resolve().parent.parent
DATA_DIR = BASE_DIR / "data"
MODEL_DIR = BASE_DIR / "models"
DATASET_PATH = DATA_DIR / "Telco-Customer-Churn.csv"
MODEL_PATH = MODEL_DIR / "churn_model.joblib"
METRICS_PATH = MODEL_DIR / "metrics.json"


def download_dataset() -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    request = urllib.request.Request(DATASET_URL, headers={"User-Agent": "PulseCRM-training/1.0"})
    with urllib.request.urlopen(request, timeout=30) as response:
        DATASET_PATH.write_bytes(response.read())


def read_dataset() -> tuple[list[dict[str, Any]], list[int]]:
    with DATASET_PATH.open(encoding="utf-8", newline="") as dataset_file:
        rows = list(csv.DictReader(dataset_file))
    required = {"tenure", "MonthlyCharges", "Contract", "Churn"}
    if not rows or not required.issubset(rows[0]):
        raise ValueError(f"Dataset must include columns: {', '.join(sorted(required))}")

    features = [
        {
            "tenure_months": float(row["tenure"]),
            "monthly_charges": float(row["MonthlyCharges"]),
            "contract_type": row["Contract"],
        }
        for row in rows
    ]
    labels = [1 if row["Churn"] == "Yes" else 0 for row in rows]
    return features, labels


def train_model() -> dict[str, float | int | str]:
    features, labels = read_dataset()
    x_train, x_test, y_train, y_test = train_test_split(
        features,
        labels,
        test_size=0.2,
        random_state=42,
        stratify=labels,
    )
    model = Pipeline(
        [
            ("features", DictVectorizer(sparse=True)),
            (
                "classifier",
                LogisticRegression(
                    class_weight="balanced",
                    max_iter=1000,
                    random_state=42,
                ),
            ),
        ]
    )
    model.fit(x_train, y_train)
    probabilities = model.predict_proba(x_test)[:, 1]
    predictions = model.predict(x_test)
    metrics: dict[str, float | int | str] = {
        "model_version": "telco-logistic-regression-1.0.0",
        "dataset": DATASET_URL,
        "dataset_license": "Apache-2.0 (IBM-Labs source repository)",
        "rows": len(features),
        "seed": 42,
        "test_size": 0.2,
        "accuracy": round(float(accuracy_score(y_test, predictions)), 4),
        "precision": round(float(precision_score(y_test, predictions, zero_division=0)), 4),
        "recall": round(float(recall_score(y_test, predictions, zero_division=0)), 4),
        "roc_auc": round(float(roc_auc_score(y_test, probabilities)), 4),
    }

    MODEL_DIR.mkdir(parents=True, exist_ok=True)
    joblib.dump(model, MODEL_PATH)
    METRICS_PATH.write_text(json.dumps(metrics, indent=2) + "\n", encoding="utf-8")
    return metrics


def main() -> None:
    parser = argparse.ArgumentParser(description="Train the PulseCRM churn model.")
    parser.add_argument("--download", action="store_true", help="Download the public Telco dataset first.")
    args = parser.parse_args()
    if args.download:
        download_dataset()
    if not DATASET_PATH.exists():
        raise FileNotFoundError(f"Dataset not found at {DATASET_PATH}; use --download first.")
    print(json.dumps(train_model(), indent=2))


if __name__ == "__main__":
    main()
