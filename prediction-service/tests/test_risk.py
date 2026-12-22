from app.risk import adjust_for_negative_sentiment


def test_negative_sentiment_lifts_score_by_intensity_from_previous_score() -> None:
    score, bonus = adjust_for_negative_sentiment(
        55,
        70,
        {"label": "negative", "score": -0.5, "confidence": 0.9},
    )

    assert score == 80
    assert bonus == 10


def test_groq_score_is_preserved_when_already_above_negative_floor() -> None:
    score, bonus = adjust_for_negative_sentiment(
        92,
        70,
        {"label": "negative", "score": -0.5, "confidence": 0.9},
    )

    assert score == 92
    assert bonus == 10


def test_negative_floor_is_capped_at_one_hundred() -> None:
    score, bonus = adjust_for_negative_sentiment(
        75,
        95,
        {"label": "negative", "score": -1.0, "confidence": 1.0},
    )

    assert score == 100
    assert bonus == 20


def test_non_negative_sentiment_does_not_adjust_score() -> None:
    score, bonus = adjust_for_negative_sentiment(
        55,
        70,
        {"label": "positive", "score": 0.8, "confidence": 0.9},
    )

    assert score == 55
    assert bonus == 0


def test_groq_negative_detection_adds_default_bonus_if_sentiment_model_misses_it() -> None:
    score, bonus = adjust_for_negative_sentiment(
        55,
        70,
        {"label": "neutral", "score": 0.1, "confidence": 0.4},
        groq_detected_negative=True,
    )

    assert score == 80
    assert bonus == 10
