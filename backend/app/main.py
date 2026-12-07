import logging
import time
import uuid
from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from sqlalchemy import func, select, text
from sqlalchemy.exc import IntegrityError, SQLAlchemyError
from sqlalchemy.orm import Session

from .config import settings
from .database import Base, engine, get_db
from . import models
from .logging_config import configure_logging
from .government_data import search_data_gov
from .eu_government_data import search_eu_data
from .uk_government_data import search_uk_data
import httpx
from .schemas import EvidenceCreate, EvidencePage, EvidenceRead, EntityCreate, EntityRead
from .security import require_api_key
from .source_registry import list_sources


configure_logging(settings.log_level)
logger = logging.getLogger("atlas.api")


@asynccontextmanager
async def lifespan(app: FastAPI):
    if settings.auto_create_schema:
        if settings.app_env not in {"development", "dev", "test", "testing"}:
            raise RuntimeError("AUTO_CREATE_SCHEMA is permitted only in development/test")
        Base.metadata.create_all(bind=engine)
    yield


app = FastAPI(
    title="ATLAS OSINT API",
    version="0.2.0",
    description="Private API foundation for lawful public-source research and evidence management.",
    lifespan=lifespan,
)

if settings.allowed_origins:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.allowed_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST"],
        allow_headers=["X-API-Key", "Content-Type", "X-Request-ID"],
        expose_headers=["X-Request-ID"],
    )


@app.middleware("http")
async def request_logging_middleware(request: Request, call_next):
    request_id = str(uuid.uuid4())
    started = time.perf_counter()
    status_code = 500
    try:
        response = await call_next(request)
        status_code = response.status_code
    except Exception as exc:
        # Keep payloads, query strings, API keys, and exception messages out of logs.
        logger.error(
            "request_unhandled_exception",
            extra={
                "request_id": request_id,
                "method": request.method,
                "path": request.url.path,
                "exception_type": type(exc).__name__,
            },
        )
        response = JSONResponse(
            status_code=500,
            content={"detail": "Internal server error", "request_id": request_id},
        )
    duration_ms = round((time.perf_counter() - started) * 1000, 2)
    response.headers["X-Request-ID"] = request_id
    logger.info(
        "http_request",
        extra={
            "request_id": request_id,
            "method": request.method,
            "path": request.url.path,
            "status_code": status_code,
            "duration_ms": duration_ms,
        },
    )
    return response


def _commit_and_refresh(db: Session, row):
    """Persist one API resource and leave the session usable after failures."""
    try:
        db.add(row)
        db.commit()
        db.refresh(row)
    except IntegrityError as exc:
        db.rollback()
        logger.warning("database_integrity_conflict")
        raise HTTPException(
            status_code=409,
            detail="Resource conflicts with an existing record",
        ) from exc
    except SQLAlchemyError as exc:
        db.rollback()
        logger.error("database_operation_failed", extra={"exception_type": type(exc).__name__})
        raise HTTPException(
            status_code=503,
            detail="Database operation failed",
        ) from exc
    return row


@app.get("/health")
def health():
    return {"status": "ok", "service": "atlas-osint-api", "version": "0.2.0"}


@app.get("/health/ready")
def readiness(db: Session = Depends(get_db)):
    try:
        db.execute(text("SELECT 1"))
    except SQLAlchemyError as exc:
        logger.error("readiness_database_check_failed", extra={"exception_type": type(exc).__name__})
        raise HTTPException(status_code=503, detail="Database is unavailable") from exc
    return {"status": "ready", "database": "available"}


@app.get("/v1/evidence", response_model=EvidencePage, dependencies=[Depends(require_api_key)])
def list_evidence(limit: int = 50, offset: int = 0, db: Session = Depends(get_db)):
    if not 1 <= limit <= 100 or offset < 0:
        raise HTTPException(status_code=422, detail="limit must be 1..100 and offset must be >= 0")
    total = db.scalar(select(func.count()).select_from(models.Evidence)) or 0
    rows = db.scalars(
        select(models.Evidence)
        .order_by(models.Evidence.collected_at.desc(), models.Evidence.id.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    return EvidencePage(items=rows, limit=limit, offset=offset, total=total)


@app.post("/v1/evidence", response_model=EvidenceRead, status_code=201, dependencies=[Depends(require_api_key)])
def create_evidence(payload: EvidenceCreate, db: Session = Depends(get_db)):
    data = payload.model_dump()
    if data["id"] is None:
        data.pop("id")
    return _commit_and_refresh(db, models.Evidence(**data))


@app.post("/v1/entities", response_model=EntityRead, status_code=201, dependencies=[Depends(require_api_key)])
def create_entity(payload: EntityCreate, db: Session = Depends(get_db)):
    data = payload.model_dump()
    if data["id"] is None:
        data.pop("id")
    return _commit_and_refresh(db, models.Entity(**data))


@app.get("/v1/entities", response_model=list[EntityRead], dependencies=[Depends(require_api_key)])
def list_entities(limit: int = 50, db: Session = Depends(get_db)):
    if not 1 <= limit <= 100:
        raise HTTPException(status_code=422, detail="limit must be 1..100")
    return db.scalars(select(models.Entity).order_by(models.Entity.name).limit(limit)).all()



@app.get("/v1/sources", dependencies=[Depends(require_api_key)])
def get_source_registry(category: str | None = None):
    """List curated public sources; catalogue entries are not live connectors."""
    if category is not None and not category.strip():
        raise HTTPException(status_code=422, detail="category must not be blank")
    return list_sources(category)

@app.get("/v1/collect/government/data-gov", dependencies=[Depends(require_api_key)])
def collect_data_gov(q: str, limit: int = 10):
    """Search official Data.gov catalogue metadata; dataset files are not downloaded."""
    normalized_query = q.strip()
    if not 2 <= len(normalized_query) <= 160:
        raise HTTPException(status_code=422, detail="q must contain 2..160 characters")
    if not 1 <= limit <= 20:
        raise HTTPException(status_code=422, detail="limit must be 1..20")
    try:
        return {
            "source_id": "data_gov",
            "query": normalized_query,
            "items": search_data_gov(normalized_query, limit),
        }
    except httpx.TimeoutException as exc:
        raise HTTPException(status_code=504, detail="Government source timed out") from exc
    except (httpx.HTTPError, ValueError) as exc:
        logger.warning("government_source_unavailable", extra={"source_id": "data_gov", "exception_type": type(exc).__name__})
        raise HTTPException(status_code=502, detail="Government source is temporarily unavailable") from exc

@app.get("/v1/collect/government/eu-data", dependencies=[Depends(require_api_key)])
def collect_eu_data(q: str, limit: int = 10):
    """Search official EU data.europa.eu catalogue metadata; dataset files are not downloaded."""
    normalized_query = q.strip()
    if not 2 <= len(normalized_query) <= 160:
        raise HTTPException(status_code=422, detail="q must contain 2..160 characters")
    if not 1 <= limit <= 20:
        raise HTTPException(status_code=422, detail="limit must be 1..20")
    try:
        return {
            "source_id": "eu_data",
            "query": normalized_query,
            "items": search_eu_data(normalized_query, limit),
        }
    except httpx.TimeoutException as exc:
        raise HTTPException(status_code=504, detail="Government source timed out") from exc
    except (httpx.HTTPError, ValueError) as exc:
        logger.warning("government_source_unavailable", extra={"source_id": "eu_data", "exception_type": type(exc).__name__})
        raise HTTPException(status_code=502, detail="Government source is temporarily unavailable") from exc

@app.get("/v1/collect/government/uk-data", dependencies=[Depends(require_api_key)])
def collect_uk_data(q: str, limit: int = 10):
    """Search official UK Data.gov.uk catalogue metadata; dataset files are not downloaded."""
    normalized_query = q.strip()
    if not 2 <= len(normalized_query) <= 160:
        raise HTTPException(status_code=422, detail="q must contain 2..160 characters")
    if not 1 <= limit <= 20:
        raise HTTPException(status_code=422, detail="limit must be 1..20")
    try:
        return {
            "source_id": "uk_data",
            "query": normalized_query,
            "items": search_uk_data(normalized_query, limit),
        }
    except httpx.TimeoutException as exc:
        raise HTTPException(status_code=504, detail="Government source timed out") from exc
    except (httpx.HTTPError, ValueError) as exc:
        logger.warning("government_source_unavailable", extra={"source_id": "uk_data", "exception_type": type(exc).__name__})
        raise HTTPException(status_code=502, detail="Government source is temporarily unavailable") from exc

