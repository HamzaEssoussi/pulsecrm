import math
from typing import Any


def adjust_for_negative_sentiment(
    groq_score: int,
    previous_score: int | None,
    sentiment: dict[str, Any] | None,
    groq_detected_negative: bool = False,
) -> tuple[int, int]:
    sentiment_is_negative = sentiment is not None and sentiment.get("label") == "negative"
    if not sentiment_is_negative and not groq_detected_negative:
        return groq_score, 0

    intensity = (
        min(1.0, max(0.0, -float(sentiment["score"])))
        if sentiment_is_negative
        else 0.5
    )
    bonus = max(1, math.ceil(intensity * 20))
    minimum_score = min(100, (previous_score or 0) + bonus)
    return max(groq_score, minimum_score), bonus
