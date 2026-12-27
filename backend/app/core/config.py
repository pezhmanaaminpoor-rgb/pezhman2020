import secrets
from pathlib import Path
from typing import List
from pydantic_settings import BaseSettings, SettingsConfigDict

APP_DIR = Path(__file__).resolve().parent.parent


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    APP_NAME: str = "ONYX Enterprise Accounting & Jewelry Management"
    BRAND_NAME: str = "ONYX"
    BRAND_SUBTITLE: str = "OMID GOLD & JEWELRY"
    APP_VERSION: str = "1.0.0"
    DEVELOPER_NAME: str = "Pezhman Aminpour"
    DEVELOPER_CREDIT: str = "Designed & Developed by Pezhman Aminpour"

    # Database: PostgreSQL in production (docker-compose), SQLite WAL fallback for local dev/tests
    DATABASE_URL: str = f"sqlite:///{APP_DIR / 'onyx.db'}"
    REDIS_URL: str = ""

    # Security
    SECRET_KEY: str = secrets.token_urlsafe(48)
    JWT_ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60
    REFRESH_TOKEN_EXPIRE_DAYS: int = 30
    BACKUP_ENCRYPTION_KEY: str = ""

    # Directories
    UPLOAD_DIR: Path = APP_DIR / "static" / "uploads"
    BACKUP_DIR: Path = APP_DIR / "backups"
    KEYS_DIR: Path = APP_DIR / "keys"
    ASSETS_DIR: Path = APP_DIR / "assets"

    # Public URLs & CORS
    PUBLIC_BASE_URL: str = "http://localhost:8080"
    CORS_ORIGINS: str = "*"

    # Bootstrap admin credentials (override via env in production)
    DEFAULT_ADMIN_USERNAME: str = "admin"
    DEFAULT_ADMIN_PASSWORD: str = "Onyx@Admin2026!"
    DEFAULT_ADMIN_FULLNAME: str = "مدیر کل ONYX"

    @property
    def cors_list(self) -> List[str]:
        if self.CORS_ORIGINS.strip() == "*":
            return ["*"]
        return [o.strip() for o in self.CORS_ORIGINS.split(",") if o.strip()]


settings = Settings()
for d in (settings.UPLOAD_DIR, settings.BACKUP_DIR, settings.KEYS_DIR):
    d.mkdir(parents=True, exist_ok=True)
