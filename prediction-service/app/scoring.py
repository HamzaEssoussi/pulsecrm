def compute_churn_score(
    complaints_30d: int,
    usage_drop_pct: float,
    unpaid_invoices: int,
    ignored_offers: int,
    sentiment_score: float,
    model_probability: float | None = None,
) -> dict:
    signals = {
        "réclamations récentes": min(complaints_30d * 15, 40),
        "baisse d'utilisation": min(max(usage_drop_pct, 0) * 0.3, 25),
        "factures impayées": min(unpaid_invoices * 8, 16),
        "offres ignorées": min(ignored_offers * 3, 9),
        "sentiment négatif": min(max(-sentiment_score, 0) * 20, 20),
    }
    rule_score = min(round(sum(signals.values())), 100)
    if model_probability is None:
        score = int(rule_score)
    else:
        probability = min(max(model_probability, 0.0), 1.0)
        score = int(round(100 * (1 - (1 - probability) * (1 - rule_score / 100))))
        signals["profil d'abonnement"] = probability * 100
    level = "HIGH" if score >= 80 else "MEDIUM" if score >= 50 else "LOW"
    reasons = [key for key, value in sorted(signals.items(), key=lambda item: -item[1]) if value > 0][:3]
    return {
        "score": score,
        "level": level,
        "reasons": reasons,
        "model_used": model_probability is not None,
        "model_probability": None if model_probability is None else round(probability, 4),
    }
