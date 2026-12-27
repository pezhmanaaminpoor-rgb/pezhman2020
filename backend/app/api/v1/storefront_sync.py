from typing import Any, Dict, List, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, WebSocket, WebSocketDisconnect
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field
from sqlalchemy import or_
from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.deps import AuthContext, record_audit, require_permission
from app.core.jalali import utcnow
from app.db.database import get_db
from app.models.entities import (
    BackupRecord,
    Category,
    Device,
    Product,
    StorefrontOrder,
    StorefrontOrderItem,
    SyncEvent,
)
from app.services.backup_service import create_encrypted_backup, restore_encrypted_backup
from app.services.invoice_service import create_invoice
from app.services.sync_service import emit_sync_event, ws_manager

router = APIRouter(tags=["Storefront, Multi-Device Sync & Backups"])


class OrderItemInput(BaseModel):
    product_id: int
    quantity: float = Field(gt=0)


class StorefrontOrderCreate(BaseModel):
    customer_name: str = Field(min_length=2, max_length=150)
    customer_phone: str = Field(min_length=6, max_length=40)
    customer_address: str = ""
    note: str = ""
    items: List[OrderItemInput]


class OrderStatusBody(BaseModel):
    status: str  # NEW, CONFIRMED, CANCELLED


class SyncMutation(BaseModel):
    idempotency_key: str
    entity_type: str  # invoice, customer, product
    operation: str = "UPSERT"
    client_version: Optional[int] = None
    entity_id: Optional[int] = None
    payload: Dict[str, Any]


class SyncPushBody(BaseModel):
    device_uuid: str
    mutations: List[SyncMutation]


# ── Public Online Storefront ──────────────────────────────────────────────────
@router.get("/storefront/products")
def storefront_catalog(
    q: str = Query(default=""),
    category_id: Optional[int] = None,
    special_only: bool = False,
    min_price: Optional[int] = None,
    max_price: Optional[int] = None,
    db: Session = Depends(get_db),
):
    query = db.query(Product).filter(Product.is_active == True, Product.show_in_storefront == True)
    if q.strip():
        like = f"%{q.strip()}%"
        query = query.filter(or_(Product.name.ilike(like), Product.sku.ilike(like), Product.description.ilike(like)))
    if category_id:
        query = query.filter(Product.category_id == category_id)
    if special_only:
        query = query.filter(Product.special_offer == True)
    if min_price is not None:
        query = query.filter(Product.sale_price >= min_price)
    if max_price is not None:
        query = query.filter(Product.sale_price <= max_price)
    products = query.order_by(Product.id.desc()).all()
    return [
        {
            "id": p.id,
            "sku": p.sku,
            "name": p.name,
            "category_id": p.category_id,
            "category_name": p.category.name if p.category else "",
            "brand_name": p.brand.name if p.brand else "ONYX",
            "purity": p.purity,
            "weight_gram": p.weight_gram,
            "sale_price": int(p.sale_price),
            "discount_percent": p.discount_percent,
            "final_price": int(round(int(p.sale_price) * (1 - p.discount_percent / 100.0))),
            "special_offer": p.special_offer,
            "in_stock": p.total_stock > 0,
            "stock_qty": p.total_stock,
            "description": p.description,
            "image_url": p.image_url,
            "images": [{"url": im.file_path, "is_primary": im.is_primary} for im in p.images],
        }
        for p in products
    ]


@router.get("/storefront/products/{product_id}")
def storefront_product_detail(product_id: int, db: Session = Depends(get_db)):
    p = db.query(Product).filter(Product.id == product_id, Product.is_active == True, Product.show_in_storefront == True).first()
    if not p:
        raise HTTPException(status_code=404, detail="محصول یافت نشد.")
    return {
        "id": p.id,
        "sku": p.sku,
        "name": p.name,
        "category_name": p.category.name if p.category else "",
        "brand_name": p.brand.name if p.brand else "ONYX",
        "purity": p.purity,
        "weight_gram": p.weight_gram,
        "sale_price": int(p.sale_price),
        "discount_percent": p.discount_percent,
        "final_price": int(round(int(p.sale_price) * (1 - p.discount_percent / 100.0))),
        "special_offer": p.special_offer,
        "in_stock": p.total_stock > 0,
        "stock_qty": p.total_stock,
        "description": p.description,
        "image_url": p.image_url,
        "images": [{"url": im.file_path, "is_primary": im.is_primary} for im in p.images],
    }


@router.get("/storefront/categories")
def storefront_categories(db: Session = Depends(get_db)):
    cats = db.query(Category).filter(Category.is_visible == True).order_by(Category.id).all()
    return [{"id": c.id, "name": c.name, "slug": c.slug} for c in cats]


@router.post("/storefront/orders", status_code=201)
def place_storefront_order(body: StorefrontOrderCreate, db: Session = Depends(get_db)):
    if not body.items:
        raise HTTPException(status_code=400, detail="سبد خرید خالی است.")
    seq = db.query(StorefrontOrder).count() + 1
    order = StorefrontOrder(
        order_number=f"ORD-{seq:06d}",
        customer_name=body.customer_name.strip(),
        customer_phone=body.customer_phone.strip(),
        customer_address=body.customer_address.strip(),
        note=body.note.strip(),
        status="NEW",
    )
    db.add(order)
    db.flush()

    total = 0
    for it in body.items:
        p = db.query(Product).filter(Product.id == it.product_id, Product.is_active == True, Product.show_in_storefront == True).first()
        if not p:
            raise HTTPException(status_code=404, detail=f"محصول با شناسه {it.product_id} یافت نشد.")
        unit_price = int(round(int(p.sale_price) * (1 - p.discount_percent / 100.0)))
        line_total = int(round(unit_price * it.quantity))
        total += line_total
        db.add(
            StorefrontOrderItem(
                order_id=order.id,
                product_id=p.id,
                product_name=p.name,
                quantity=it.quantity,
                unit_price=unit_price,
                line_total=line_total,
            )
        )
    order.total_amount = total
    emit_sync_event(db, "order", order.id, "UPSERT", {"order_number": order.order_number, "total_amount": total})
    db.commit()
    return {"id": order.id, "order_number": order.order_number, "total_amount": total, "status": order.status}


@router.get("/orders")
def list_admin_orders(auth: AuthContext = Depends(require_permission("storefront.manage")), db: Session = Depends(get_db)):
    orders = db.query(StorefrontOrder).order_by(StorefrontOrder.id.desc()).all()
    return [
        {
            "id": o.id,
            "order_number": o.order_number,
            "customer_name": o.customer_name,
            "customer_phone": o.customer_phone,
            "customer_address": o.customer_address,
            "note": o.note,
            "status": o.status,
            "total_amount": int(o.total_amount),
            "linked_invoice_id": o.linked_invoice_id,
            "items": [{"product_id": it.product_id, "product_name": it.product_name, "quantity": it.quantity, "unit_price": int(it.unit_price), "line_total": int(it.line_total)} for it in o.items],
            "created_at": o.created_at.isoformat() if o.created_at else None,
        }
        for o in orders
    ]


@router.post("/orders/{order_id}/convert-invoice")
def convert_order_to_invoice(order_id: int, auth: AuthContext = Depends(require_permission("invoice.create")), db: Session = Depends(get_db)):
    o = db.query(StorefrontOrder).filter(StorefrontOrder.id == order_id).first()
    if not o:
        raise HTTPException(status_code=404, detail="سفارش یافت نشد.")
    if o.linked_invoice_id:
        raise HTTPException(status_code=400, detail="این سفارش قبلاً به فاکتور تبدیل شده است.")
    inv = create_invoice(
        db,
        {
            "invoice_type": "SALE",
            "customer_name": o.customer_name,
            "customer_phone": o.customer_phone,
            "paid_amount": o.total_amount,
            "notes": f"تبدیل از سفارش آنلاین {o.order_number}",
            "items": [{"product_id": it.product_id, "quantity": it.quantity, "unit_price": it.unit_price} for it in o.items],
        },
        auth.user,
        auth.device_uuid,
    )
    o.status = "INVOICED"
    o.linked_invoice_id = inv.id
    db.commit()
    return {"order_id": o.id, "invoice_id": inv.id, "invoice_number": inv.invoice_number}


@router.patch("/orders/{order_id}/status")
def update_order_status(order_id: int, body: OrderStatusBody, auth: AuthContext = Depends(require_permission("storefront.manage")), db: Session = Depends(get_db)):
    o = db.query(StorefrontOrder).filter(StorefrontOrder.id == order_id).first()
    if not o:
        raise HTTPException(status_code=404, detail="سفارش یافت نشد.")
    o.status = body.status.upper()
    db.commit()
    return {"id": o.id, "status": o.status}


# ── Multi-Device Synchronization & WebSocket ──────────────────────────────────
@router.get("/sync/pull")
def sync_pull(
    since_seq: int = Query(default=0, ge=0),
    limit: int = Query(default=200, le=500),
    auth: AuthContext = Depends(require_permission("sync.use")),
    db: Session = Depends(get_db),
):
    events = db.query(SyncEvent).filter(SyncEvent.seq > since_seq).order_by(SyncEvent.seq.asc()).limit(limit).all()
    latest = events[-1].seq if events else since_seq
    if auth.device_uuid:
        dev = db.query(Device).filter(Device.device_uuid == auth.device_uuid).first()
        if dev:
            dev.last_sync_seq = max(dev.last_sync_seq, latest)
            dev.last_seen_at = utcnow()
            db.commit()
    return {
        "latest_seq": latest,
        "count": len(events),
        "events": [
            {
                "seq": ev.seq,
                "entity_type": ev.entity_type,
                "entity_id": ev.entity_id,
                "operation": ev.operation,
                "payload": ev.payload_json,
                "device_uuid": ev.device_uuid,
                "created_at": ev.created_at.isoformat() if ev.created_at else None,
            }
            for ev in events
        ],
    }


@router.post("/sync/push")
def sync_push(body: SyncPushBody, auth: AuthContext = Depends(require_permission("sync.use")), db: Session = Depends(get_db)):
    results = []
    for mut in body.mutations:
        if mut.entity_type == "invoice" and mut.operation == "UPSERT":
            payload = dict(mut.payload)
            payload["idempotency_key"] = mut.idempotency_key
            try:
                inv = create_invoice(db, payload, auth.user, body.device_uuid)
                results.append({"idempotency_key": mut.idempotency_key, "status": "APPLIED", "server_id": inv.id, "invoice_number": inv.invoice_number})
            except ValueError as exc:
                results.append({"idempotency_key": mut.idempotency_key, "status": "REJECTED", "error": str(exc)})
        elif mut.entity_type == "product" and mut.entity_id:
            p = db.query(Product).filter(Product.id == mut.entity_id).first()
            if not p:
                results.append({"idempotency_key": mut.idempotency_key, "status": "NOT_FOUND"})
                continue
            if mut.client_version is not None and mut.client_version < p.version:
                results.append({
                    "idempotency_key": mut.idempotency_key,
                    "status": "CONFLICT",
                    "server_version": p.version,
                    "server_data": {"sale_price": p.sale_price, "total_stock": p.total_stock},
                })
                continue
            for k in ("sale_price", "purchase_price", "name", "description"):
                if k in mut.payload:
                    setattr(p, k, mut.payload[k])
            p.version += 1
            emit_sync_event(db, "product", p.id, "UPSERT", {"version": p.version}, body.device_uuid, auth.user.id)
            results.append({"idempotency_key": mut.idempotency_key, "status": "APPLIED", "server_version": p.version})
        else:
            results.append({"idempotency_key": mut.idempotency_key, "status": "UNSUPPORTED"})
    db.commit()
    return {"results": results}


@router.websocket("/ws")
async def websocket_sync_endpoint(ws: WebSocket, device_uuid: str = ""):
    await ws_manager.connect(ws, device_uuid)
    try:
        while True:
            msg = await ws.receive_text()
            if msg == "ping":
                await ws.send_text("pong")
    except WebSocketDisconnect:
        ws_manager.disconnect(ws)


# ── Encrypted Backup & Restore ────────────────────────────────────────────────
@router.get("/backups")
def list_backups(auth: AuthContext = Depends(require_permission("backup.view")), db: Session = Depends(get_db)):
    rows = db.query(BackupRecord).order_by(BackupRecord.id.desc()).all()
    return [
        {
            "id": b.id,
            "filename": b.filename,
            "backup_type": b.backup_type,
            "size_bytes": int(b.size_bytes),
            "sha256": b.sha256,
            "encrypted": b.encrypted,
            "created_at": b.created_at.isoformat() if b.created_at else None,
        }
        for b in rows
    ]


@router.post("/backups", status_code=201)
def run_backup(auth: AuthContext = Depends(require_permission("backup.manage")), db: Session = Depends(get_db)):
    rec = create_encrypted_backup(db, backup_type="MANUAL", user_id=auth.user.id)
    record_audit(db, "BACKUP_CREATED", "backup", str(rec.id), {"filename": rec.filename}, auth=auth)
    db.commit()
    return {"id": rec.id, "filename": rec.filename, "size_bytes": int(rec.size_bytes), "sha256": rec.sha256}


@router.post("/backups/{backup_id}/restore-verify")
def verify_and_restore_backup(backup_id: int, auth: AuthContext = Depends(require_permission("backup.manage")), db: Session = Depends(get_db)):
    rec = db.query(BackupRecord).filter(BackupRecord.id == backup_id).first()
    if not rec:
        raise HTTPException(status_code=404, detail="نسخه پشتیبان یافت نشد.")
    try:
        res = restore_encrypted_backup(db, rec)
    except (FileNotFoundError, ValueError) as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    record_audit(db, "BACKUP_RESTORE_VERIFIED", "backup", str(rec.id), {"filename": rec.filename}, auth=auth)
    db.commit()
    return res


@router.get("/backups/{backup_id}/download")
def download_backup(backup_id: int, auth: AuthContext = Depends(require_permission("backup.manage")), db: Session = Depends(get_db)):
    rec = db.query(BackupRecord).filter(BackupRecord.id == backup_id).first()
    if not rec:
        raise HTTPException(status_code=404, detail="نسخه پشتیبان یافت نشد.")
    path = settings.BACKUP_DIR / rec.filename
    if not path.exists():
        raise HTTPException(status_code=404, detail="فایل پشتیبان موجود نیست.")
    return FileResponse(path, filename=rec.filename, media_type="application/octet-stream")
