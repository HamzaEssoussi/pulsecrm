import logging
import os
import threading
from contextlib import asynccontextmanager
from collections import Counter
from datetime import datetime
from typing import Annotated
from uuid import UUID

from confluent_kafka import KafkaException
from confluent_kafka.admin import AdminClient
from fastapi import Depends, FastAPI, status
from fastapi.responses import JSONResponse
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select, text
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from .database import Base, SessionLocal, engine, get_db
from .kafka import EventConsumer
from .models import AnalyticsEvent

ALERT_THRESHOLD = int(os.getenv("ALERT_THRESHOLD", "80"))
logger = logging.getLogger(__name__)
_schema_initialized = False
_schema_lock = threading.Lock()
DbSession = Annotated[Session, Depends(get_db)]


class EventRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    event_type: str = Field(alias="eventType", min_length=1, max_length=64)
    customer_id: int | None = Field(default=None, alias="customerId", ge=1)
    task_id: int | None = Field(default=None, alias="taskId", ge=1)
    customer_name: str | None = Field(default=None, alias="customerName", max_length=255)
    agent_name: str | None = Field(default=None, alias="agentName", max_length=255)
    score: int | None = Field(default=None, ge=0, le=100)
    risk_level: str | None = Field(default=None, alias="riskLevel", max_length=16)
    status: str | None = Field(default=None, max_length=32)
    occurred_at: datetime = Field(alias="occurredAt")


def _persist_event(event: EventRequest, db: Session) -> dict[str, str]:
    existing = db.get(AnalyticsEvent, str(event.event_id))
    if existing is not None:
        return {"status": "duplicate", "eventId": str(event.event_id)}

    db.add(
        AnalyticsEvent(
            event_id=str(event.event_id),
            event_type=event.event_type,
            customer_id=event.customer_id,
            task_id=event.task_id,
            customer_name=event.customer_name,
            agent_name=event.agent_name,
            score=event.score,
            risk_level=event.risk_level,
            status=event.status,
            occurred_at=event.occurred_at,
        )
    )
    db.commit()
    return {"status": "accepted", "eventId": str(event.event_id)}


def _consume_envelope(envelope: dict[str, object]) -> None:
    event = EventRequest.model_validate({
        **envelope["payload"],
        "eventId": envelope["eventId"],
        "eventType": envelope["type"],
        "occurredAt": envelope["timestamp"],
    })
    with SessionLocal() as db:
        _persist_event(event, db)


def _database_ready() -> bool:
    global _schema_initialized
    try:
        with _schema_lock:
            if not _schema_initialized:
                Base.metadata.create_all(bind=engine)
                _schema_initialized = True
        with engine.connect() as connection:
            connection.execute(text("SELECT 1"))
    except SQLAlchemyError as error:
        logger.warning("Database readiness check failed: %s", error)
        return False
    return True


def _kafka_ready() -> bool:
    try:
        AdminClient({
            "bootstrap.servers": os.getenv("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"),
            "socket.timeout.ms": 2000,
        }).list_topics(timeout=2)
    except KafkaException as error:
        logger.warning("Kafka readiness check failed: %s", error)
        return False
    return True


@asynccontextmanager
async def lifespan(_app: FastAPI):
    bootstrap_servers = os.getenv("KAFKA_BOOTSTRAP_SERVERS")
    consumer = None
    try:
        _database_ready()
        if bootstrap_servers:
            consumer = EventConsumer(
                bootstrap_servers,
                ["customer-events", "interaction-events", "prediction-events", "retention-events"],
                "analytics-service",
                _consume_envelope,
            )
            consumer.start()
        yield
    finally:
        try:
            if consumer is not None:
                consumer.stop()
        finally:
            engine.dispose()


app = FastAPI(title="PulseCRM Analytics Service", version="0.1.0", lifespan=lifespan)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "UP"}


@app.get("/ready")
def ready() -> JSONResponse:
    checks = {
        "postgres": "UP" if _database_ready() else "DOWN",
        "kafka": "UP" if _kafka_ready() else "DOWN",
    }
    if "DOWN" in checks.values():
        return JSONResponse(status_code=503, content={"status": "DOWN", "checks": checks})
    return JSONResponse(content={"status": "UP", "checks": checks})


@app.post("/api/events", status_code=status.HTTP_202_ACCEPTED)
def ingest_event(event: EventRequest, db: DbSession) -> dict[str, str]:
    return _persist_event(event, db)


def _events(db: Session) -> list[AnalyticsEvent]:
    return list(db.scalars(select(AnalyticsEvent).order_by(AnalyticsEvent.occurred_at)).all())


def _latest_customer_events(events: list[AnalyticsEvent]) -> dict[int, AnalyticsEvent]:
    latest: dict[int, AnalyticsEvent] = {}
    for event in events:
        if event.customer_id is not None and event.event_type in {"CUSTOMER_CREATED", "CHURN_SCORE_UPDATED"}:
            latest[event.customer_id] = event
    return latest


def _task_state(events: list[AnalyticsEvent]) -> tuple[dict[int, AnalyticsEvent], dict[int, datetime]]:
    latest: dict[int, AnalyticsEvent] = {}
    created: dict[int, datetime] = {}
    for event in events:
        if event.task_id is None:
            continue
        if event.event_type == "TASK_CREATED":
            created.setdefault(event.task_id, event.occurred_at)
        if event.event_type in {"TASK_CREATED", "TASK_STATUS_UPDATED"}:
            latest[event.task_id] = event
    return latest, created


def _retention_metrics(events: list[AnalyticsEvent]) -> dict[str, float | int]:
    task_states, created_at = _task_state(events)
    counts = Counter(event.status for event in task_states.values())
    completed = counts["DONE"]
    failed = counts["FAILED"]
    closed = completed + failed
    durations = [
        (event.occurred_at - created_at[task_id]).total_seconds() / 60
        for task_id, event in task_states.items()
        if task_id in created_at and event.status in {"DONE", "FAILED"}
    ]
    return {
        "total_tasks": len(task_states),
        "open_tasks": counts["OPEN"],
        "in_progress_tasks": counts["IN_PROGRESS"],
        "completed_tasks": completed,
        "failed_tasks": failed,
        "retention_rate": round(completed / closed, 4) if closed else 0.0,
        "average_resolution_minutes": round(sum(durations) / len(durations), 2) if durations else 0.0,
    }


@app.get("/stats/overview")
def overview(db: DbSession) -> dict[str, object]:
    events = _events(db)
    customers = _latest_customer_events(events)
    distribution = Counter(
        event.risk_level
        for event in customers.values()
        if event.risk_level in {"LOW", "MEDIUM", "HIGH"}
    )
    active_tasks = sum(
        event.status in {"OPEN", "IN_PROGRESS"}
        for event in _task_state(events)[0].values()
    )
    return {
        "total_customers": len(customers),
        "customers_at_risk": sum(
            (event.score or 0) >= ALERT_THRESHOLD for event in customers.values()
        ),
        "risk_distribution": {
            level: distribution[level] for level in ("LOW", "MEDIUM", "HIGH")
        },
        "total_interactions": sum(
            event.event_type in {
                "COMPLAINT_CREATED",
                "CALL_CREATED",
                "EMAIL_CREATED",
                "OFFER_CREATED",
                "OFFER_RESPONSE_CREATED",
            }
            for event in events
        ),
        "active_tasks": active_tasks,
    }


@app.get("/stats/retention")
def retention_stats(db: DbSession) -> dict[str, float | int]:
    return _retention_metrics(_events(db))


@app.get("/stats/agents")
def agent_stats(db: DbSession) -> list[dict[str, str | int | float]]:
    events = _events(db)
    customer_counts: Counter[str] = Counter()
    for customer in _latest_customer_events(events).values():
        customer_counts[customer.agent_name or "Unassigned"] += 1

    task_states, _ = _task_state(events)
    tasks_by_agent: dict[str, Counter[str]] = {}
    for task in task_states.values():
        agent = task.agent_name or "Unassigned"
        counts = tasks_by_agent.setdefault(agent, Counter())
        counts["total"] += 1
        if task.status in {"DONE", "FAILED"}:
            counts["closed"] += 1
        if task.status == "DONE":
            counts["completed"] += 1

    agents = set(customer_counts) | set(tasks_by_agent)
    return [
        {
            "agent_name": name,
            "customers": customer_counts[name],
            "tasks": tasks_by_agent.get(name, Counter())["total"],
            "completed_tasks": tasks_by_agent.get(name, Counter())["completed"],
            "completion_rate": round(
                tasks_by_agent.get(name, Counter())["completed"]
                / max(tasks_by_agent.get(name, Counter())["closed"], 1),
                4,
            ),
        }
        for name in sorted(agents)
    ]
