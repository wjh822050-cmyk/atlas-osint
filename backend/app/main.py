from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError, SQLAlchemyError
from sqlalchemy.orm import Session

from .config import settings
from .database import Base, engine, get_db
from . import models
from .schemas import EvidenceCreate, EvidencePage, EvidenceRead, EntityCreate, EntityRead
from .security import require_api_key


@asynccontextmanager
async def lifespan(app: FastAPI):
    if settings.auto_create_schema:
        Base.metadata.create_all(bind=engine)
    yield


app = FastAPI(
    title="ATLAS OSINT API",
    version="0.1.0",
    description="Private API foundation for lawful public-source research and evidence management.",
    lifespan=lifespan,
)

if settings.allowed_origins:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.allowed_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST"],
        allow_headers=["X-API-Key", "Content-Type"],
    )


def _commit_and_refresh(db: Session, row):
    """Persist one API resource and leave the session usable after failures."""
    try:
        db.add(row)
        db.commit()
        db.refresh(row)
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Resource conflicts with an existing record",
        ) from exc
    except SQLAlchemyError as exc:
        db.rollback()
        raise HTTPException(
            status_code=503,
            detail="Database operation failed",
        ) from exc
    return row


@app.get("/health")
def health():
    return {"status": "ok", "service": "atlas-osint-api", "version": "0.1.0"}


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
    row = models.Evidence(**data)
    return _commit_and_refresh(db, row)


@app.post("/v1/entities", response_model=EntityRead, status_code=201, dependencies=[Depends(require_api_key)])
def create_entity(payload: EntityCreate, db: Session = Depends(get_db)):
    data = payload.model_dump()
    if data["id"] is None:
        data.pop("id")
    row = models.Entity(**data)
    return _commit_and_refresh(db, row)


@app.get("/v1/entities", response_model=list[EntityRead], dependencies=[Depends(require_api_key)])
def list_entities(limit: int = 50, db: Session = Depends(get_db)):
    if not 1 <= limit <= 100:
        raise HTTPException(status_code=422, detail="limit must be 1..100")
    return db.scalars(select(models.Entity).order_by(models.Entity.name).limit(limit)).all()
