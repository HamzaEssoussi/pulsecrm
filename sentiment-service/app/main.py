import os
import socket
from ipaddress import ip_address
from typing import Any
from urllib.error import URLError
from urllib.request import urlopen

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from .events import handle_customer_event
from .dapr import DaprPublisher
from .model import analyze_sentiment


app = FastAPI(title="PulseCRM Sentiment Service", version="0.1.0")
publisher = DaprPublisher()


class SentimentRequest(BaseModel):
    text: str = Field("", max_length=4000)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "UP"}


def _postgres_ready() -> bool:
    try:
        with socket.create_connection(
            (os.getenv("DB_HOST", "localhost"), int(os.getenv("DB_PORT", "5432"))),
            timeout=2,
        ):
            return True
    except OSError:
        return False


def _dapr_ready() -> bool:
    try:
        with urlopen(
            f"http://127.0.0.1:{os.getenv('DAPR_HTTP_PORT', '3500')}/v1.0/healthz",
            timeout=2,
        ) as response:
            return response.status in (200, 204)
    except (OSError, URLError):
        return False


@app.get("/ready")
def ready() -> JSONResponse:
    checks = {
        "postgres": "UP" if _postgres_ready() else "DOWN",
        "dapr": "UP" if _dapr_ready() else "DOWN",
    }
    if "DOWN" in checks.values():
        return JSONResponse(status_code=503, content={"status": "DOWN", "checks": checks})
    return JSONResponse(content={"status": "UP", "checks": checks})


def _require_dapr_loopback(request: Request) -> None:
    client = request.client
    if client is None:
        raise HTTPException(status_code=404)
    try:
        is_loopback = ip_address(client.host).is_loopback
    except ValueError:
        is_loopback = False
    if not is_loopback:
        raise HTTPException(status_code=404)


@app.get("/dapr/subscribe")
def dapr_subscriptions(request: Request) -> list[dict[str, str]]:
    _require_dapr_loopback(request)
    return [{
        "pubsubname": "pubsub",
        "topic": "customer-events",
        "route": "/dapr/customer-events",
    }]


@app.post("/dapr/customer-events")
def receive_customer_event(event: dict[str, Any], request: Request) -> dict[str, str]:
    _require_dapr_loopback(request)
    handle_customer_event(event, publisher)
    return {"status": "SUCCESS"}


@app.post("/sentiment")
def sentiment(request: SentimentRequest) -> dict[str, float | str]:
    return analyze_sentiment(request.text)
