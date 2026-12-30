from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from app.api.v1 import accounting_invoices, auth_users, inventory_excel, storefront_sync
from app.core.config import settings
from app.db.database import Base, SessionLocal, engine
from app.db.migrations import ensure_schema_migrations
from app.db.seed import seed_initial_data


@asynccontextmanager
async def lifespan(_app: FastAPI):
    Base.metadata.create_all(bind=engine)
    ensure_schema_migrations(engine)
    db = SessionLocal()
    try:
        seed_initial_data(db)
    finally:
        db.close()
    yield


app = FastAPI(
    title=settings.APP_NAME,
    version=settings.APP_VERSION,
    description=(
        "ONYX Enterprise Accounting, Inventory, Anti-Fraud Invoicing, Excel Image Import, "
        "Multi-Device Real-Time Sync & Online Storefront API — Designed & Developed by Pezhman Aminpour."
    ),
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.cors_list,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

settings.UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
app.mount("/uploads", StaticFiles(directory=str(settings.UPLOAD_DIR)), name="uploads")

# Mount all v1 routers
API_PREFIX = "/api/v1"
app.include_router(auth_users.router, prefix=API_PREFIX)
app.include_router(inventory_excel.router, prefix=API_PREFIX)
app.include_router(accounting_invoices.router, prefix=API_PREFIX)
app.include_router(storefront_sync.router, prefix=API_PREFIX)


@app.get("/health")
def health_check():
    return {
        "status": "ok",
        "brand": f"{settings.BRAND_NAME} - {settings.BRAND_SUBTITLE}",
        "version": settings.APP_VERSION,
        "developer": settings.DEVELOPER_NAME,
    }
