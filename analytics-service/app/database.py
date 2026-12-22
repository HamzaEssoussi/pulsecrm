import os
from collections.abc import Generator

from sqlalchemy import URL, create_engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker
from sqlalchemy.pool import StaticPool

database_url = os.getenv("DATABASE_URL")
if database_url is None:
    if os.getenv("DB_HOST"):
        database_url = URL.create(
            drivername="postgresql+psycopg",
            username=os.getenv("DB_USER", "pulsecrm"),
            password=os.getenv("DB_PASSWORD"),
            host=os.getenv("DB_HOST", "localhost"),
            port=int(os.getenv("DB_PORT", "5432")),
            database=os.getenv("DB_NAME", "analytics_db"),
        )
    else:
        database_url = "sqlite:///./analytics.db"
engine_options: dict[str, object] = {"pool_pre_ping": True}
if str(database_url).startswith("sqlite"):
    engine_options["connect_args"] = {"check_same_thread": False}
    if str(database_url) in {"sqlite://", "sqlite:///:memory:"}:
        engine_options["poolclass"] = StaticPool
else:
    engine_options["connect_args"] = {"connect_timeout": 2}

engine = create_engine(database_url, **engine_options)
SessionLocal = sessionmaker(bind=engine, autoflush=False, expire_on_commit=False)


class Base(DeclarativeBase):
    pass


def get_db() -> Generator[Session, None, None]:
    session = SessionLocal()
    try:
        yield session
    finally:
        session.close()
