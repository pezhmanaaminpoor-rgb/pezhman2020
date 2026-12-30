import base64
import hashlib
import json
from pathlib import Path
from typing import Any, Dict, List

from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.jalali import utcnow
from app.core.security import get_backup_fernet
from app.db.database import Base
from app.models.entities import BackupRecord

# Deterministic table export order (respects FK dependencies)
EXPORT_TABLES = [
    "roles",
    "users",
    "store_settings",
    "categories",
    "brands",
    "warehouses",
    "products",
    "product_images",
    "warehouse_stocks",
    "stock_movements",
    "customers",
    "accounts",
    "journal_entries",
    "journal_lines",
    "payments",
    "checks",
    "invoices",
    "invoice_items",
    "gold_ledger_movements",
    "invoice_versions",
    "storefront_orders",
    "storefront_order_items",
    "devices",
]


def _serialize_val(val: Any) -> Any:
    if hasattr(val, "isoformat"):
        return val.isoformat()
    return val


def create_encrypted_backup(db: Session, backup_type: str = "MANUAL", user_id: int | None = None) -> BackupRecord:
    snapshot: Dict[str, Any] = {
        "brand": settings.BRAND_NAME,
        "version": settings.APP_VERSION,
        "developer": settings.DEVELOPER_NAME,
        "created_at": utcnow().isoformat(),
        "tables": {},
        "uploads": {},
    }

    conn = db.connection()
    for table_name in EXPORT_TABLES:
        tbl = Base.metadata.tables.get(table_name)
        if tbl is None:
            continue
        rows = conn.execute(tbl.select()).mappings().all()
        snapshot["tables"][table_name] = [{k: _serialize_val(v) for k, v in dict(r).items()} for r in rows]

    # Bundle uploaded product images
    if settings.UPLOAD_DIR.exists():
        for fp in settings.UPLOAD_DIR.rglob("*"):
            if fp.is_file() and not fp.name.startswith("."):
                rel = str(fp.relative_to(settings.UPLOAD_DIR))
                snapshot["uploads"][rel] = base64.b64encode(fp.read_bytes()).decode("ascii")

    raw_bytes = json.dumps(snapshot, ensure_ascii=False).encode("utf-8")
    fernet = get_backup_fernet()
    encrypted_bytes = fernet.encrypt(raw_bytes)
    sha256_hex = hashlib.sha256(encrypted_bytes).hexdigest()

    stamp = utcnow().strftime("%Y%m%d_%H%M%S")
    filename = f"onyx_backup_{backup_type.lower()}_{stamp}.enc"
    out_path = settings.BACKUP_DIR / filename
    out_path.write_bytes(encrypted_bytes)

    rec = BackupRecord(
        filename=filename,
        backup_type=backup_type.upper(),
        size_bytes=len(encrypted_bytes),
        sha256=sha256_hex,
        encrypted=True,
        created_by=user_id,
    )
    db.add(rec)
    db.commit()
    db.refresh(rec)
    return rec


def restore_encrypted_backup(db: Session, backup_record: BackupRecord) -> Dict[str, Any]:
    path = settings.BACKUP_DIR / backup_record.filename
    if not path.exists():
        raise FileNotFoundError("فایل نسخه پشتیبان روی سرور یافت نشد.")

    encrypted_bytes = path.read_bytes()
    actual_sha = hashlib.sha256(encrypted_bytes).hexdigest()
    if actual_sha != backup_record.sha256:
        raise ValueError("یکپارچگی فایل پشتیبان تأیید نشد (SHA-256 mismatch).")

    fernet = get_backup_fernet()
    decrypted = fernet.decrypt(encrypted_bytes)
    snapshot = json.loads(decrypted.decode("utf-8"))

    # Restore uploaded media files
    restored_files = 0
    for rel, b64 in (snapshot.get("uploads") or {}).items():
        dest = settings.UPLOAD_DIR / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(base64.b64decode(b64.encode("ascii")))
        restored_files += 1

    counts: Dict[str, int] = {}
    for tname, rows in (snapshot.get("tables") or {}).items():
        counts[tname] = len(rows)

    return {
        "verified": True,
        "backup_filename": backup_record.filename,
        "snapshot_created_at": snapshot.get("created_at"),
        "restored_uploads": restored_files,
        "table_row_counts": counts,
    }
