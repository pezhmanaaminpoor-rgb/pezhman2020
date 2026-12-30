import hashlib
import io
import re
import uuid
from pathlib import Path
from typing import Any, Dict, List, Optional

import openpyxl
from fastapi import APIRouter, Depends, File, Form, HTTPException, Query, UploadFile
from fastapi.responses import StreamingResponse
from pydantic import BaseModel
from sqlalchemy import or_
from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.deps import AuthContext, record_audit, require_permission
from app.db.database import get_db
from app.models.entities import (
    Brand,
    Category,
    ExcelImportJob,
    Product,
    ProductImage,
    StockMovement,
    StoreSetting,
    Warehouse,
    WarehouseStock,
)
from app.services.excel_service import analyze_excel_upload, commit_excel_job
from app.services.gold_service import calculate_jewelry_pricing
from app.services.sync_service import emit_sync_event

router = APIRouter(tags=["Inventory, Products & Excel Import"])


class NameBody(BaseModel):
    name: str
    description: str = ""
    is_visible: bool = True


class WarehouseBody(BaseModel):
    code: str
    name: str
    location: str = ""
    is_default: bool = False


class ProductCreate(BaseModel):
    sku: str
    barcode: Optional[str] = None
    name: str
    category_id: Optional[int] = None
    brand_id: Optional[int] = None
    purity: str = "18K"
    weight_gram: float = 0.0
    stone_weight_gram: float = 0.0
    ojrat_type: str = "PERCENT"
    ojrat_value: float = 0.0
    profit_percent: float = 7.0
    use_live_gold_price: bool = False
    purchase_price: int = 0
    sale_price: int = 0
    discount_percent: float = 0.0
    special_offer: bool = False
    min_stock: float = 1.0
    initial_stock: float = 0.0
    warehouse_id: Optional[int] = None
    unit: str = "عدد"
    description: str = ""
    show_in_storefront: bool = True


class ProductUpdate(BaseModel):
    name: Optional[str] = None
    barcode: Optional[str] = None
    category_id: Optional[int] = None
    brand_id: Optional[int] = None
    purity: Optional[str] = None
    weight_gram: Optional[float] = None
    stone_weight_gram: Optional[float] = None
    ojrat_type: Optional[str] = None
    ojrat_value: Optional[float] = None
    profit_percent: Optional[float] = None
    use_live_gold_price: Optional[bool] = None
    purchase_price: Optional[int] = None
    sale_price: Optional[int] = None
    discount_percent: Optional[float] = None
    special_offer: Optional[bool] = None
    min_stock: Optional[float] = None
    unit: Optional[str] = None
    description: Optional[str] = None
    show_in_storefront: Optional[bool] = None
    is_active: Optional[bool] = None


class StockMoveBody(BaseModel):
    product_id: int
    warehouse_id: int
    target_warehouse_id: Optional[int] = None
    movement_type: str  # IN, OUT, RETURN, TRANSFER, ADJUST
    quantity: float
    note: str = ""


class ExcelCommitBody(BaseModel):
    rows: Optional[List[Dict[str, Any]]] = None


def _serialize_product(p: Product, gold_rate_18k: int = 5500000) -> Dict[str, Any]:
    effective_price = int(p.sale_price)
    if p.use_live_gold_price and p.weight_gram > 0:
        calc = calculate_jewelry_pricing(
            weight_gram=p.weight_gram,
            stone_weight_gram=p.stone_weight_gram,
            purity=p.purity,
            gold_rate_18k=gold_rate_18k,
            ojrat_type=p.ojrat_type,
            ojrat_value=p.ojrat_value,
            profit_percent=p.profit_percent,
            apply_tax=False,
        )
        effective_price = int(calc["unit_price"])

    return {
        "id": p.id,
        "sku": p.sku,
        "barcode": p.barcode,
        "name": p.name,
        "category_id": p.category_id,
        "category_name": p.category.name if p.category else "",
        "brand_id": p.brand_id,
        "brand_name": p.brand.name if p.brand else "",
        "purity": p.purity,
        "weight_gram": p.weight_gram,
        "stone_weight_gram": p.stone_weight_gram,
        "ojrat_type": p.ojrat_type,
        "ojrat_value": p.ojrat_value,
        "profit_percent": p.profit_percent,
        "use_live_gold_price": p.use_live_gold_price,
        "purchase_price": int(p.purchase_price),
        "sale_price": effective_price,
        "fixed_sale_price": int(p.sale_price),
        "discount_percent": p.discount_percent,
        "special_offer": p.special_offer,
        "min_stock": p.min_stock,
        "total_stock": p.total_stock,
        "low_stock": p.total_stock <= p.min_stock,
        "unit": p.unit,
        "description": p.description,
        "image_url": p.image_url,
        "images": [{"id": im.id, "url": im.file_path, "is_primary": im.is_primary} for im in p.images],
        "show_in_storefront": p.show_in_storefront,
        "is_active": p.is_active,
        "version": p.version,
        "updated_at": p.updated_at.isoformat() if p.updated_at else None,
    }


@router.get("/categories")
def list_categories(db: Session = Depends(get_db)):
    cats = db.query(Category).order_by(Category.id).all()
    return [{"id": c.id, "name": c.name, "slug": c.slug, "is_visible": c.is_visible} for c in cats]


@router.post("/categories", status_code=201)
def create_category(body: NameBody, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    slug = re.sub(r"[^\w\-]+", "-", body.name.strip().lower()).strip("-") or f"cat-{uuid.uuid4().hex[:6]}"
    c = Category(name=body.name.strip(), slug=slug, is_visible=body.is_visible)
    db.add(c)
    db.commit()
    db.refresh(c)
    return {"id": c.id, "name": c.name, "slug": c.slug}


@router.get("/brands")
def list_brands(db: Session = Depends(get_db)):
    return [{"id": b.id, "name": b.name, "description": b.description} for b in db.query(Brand).order_by(Brand.id).all()]


@router.post("/brands", status_code=201)
def create_brand(body: NameBody, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    b = Brand(name=body.name.strip(), description=body.description)
    db.add(b)
    db.commit()
    db.refresh(b)
    return {"id": b.id, "name": b.name}


@router.get("/warehouses")
def list_warehouses(auth: AuthContext = Depends(require_permission("inventory.view")), db: Session = Depends(get_db)):
    whs = db.query(Warehouse).order_by(Warehouse.id).all()
    return [
        {"id": w.id, "code": w.code, "name": w.name, "location": w.location, "is_default": w.is_default, "is_active": w.is_active}
        for w in whs
    ]


@router.post("/warehouses", status_code=201)
def create_warehouse(body: WarehouseBody, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    if body.is_default:
        db.query(Warehouse).update({"is_default": False})
    w = Warehouse(code=body.code.strip().upper(), name=body.name.strip(), location=body.location, is_default=body.is_default)
    db.add(w)
    db.commit()
    db.refresh(w)
    return {"id": w.id, "code": w.code, "name": w.name}


@router.get("/products")
def list_products(
    q: str = Query(default=""),
    category_id: Optional[int] = None,
    low_stock_only: bool = False,
    auth: AuthContext = Depends(require_permission("inventory.view")),
    db: Session = Depends(get_db),
):
    query = db.query(Product).filter(Product.is_active == True)
    if q.strip():
        like = f"%{q.strip()}%"
        query = query.filter(or_(Product.name.ilike(like), Product.sku.ilike(like), Product.barcode.ilike(like)))
    if category_id:
        query = query.filter(Product.category_id == category_id)
    if low_stock_only:
        query = query.filter(Product.total_stock <= Product.min_stock)
    products = query.order_by(Product.id.desc()).all()
    store = db.query(StoreSetting).first()
    rate = int(store.gold_rate_18k) if store else 5500000
    return [_serialize_product(p, rate) for p in products]


@router.get("/products/barcode/{code}")
def lookup_product_by_barcode(
    code: str,
    auth: AuthContext = Depends(require_permission("inventory.view")),
    db: Session = Depends(get_db),
):
    cleaned = code.strip()
    p = db.query(Product).filter(or_(Product.barcode == cleaned, Product.sku == cleaned)).first()
    if not p:
        raise HTTPException(status_code=404, detail="محصولی با این بارکد یا کد کالا یافت نشد.")
    store = db.query(StoreSetting).first()
    return _serialize_product(p, int(store.gold_rate_18k) if store else 5500000)


@router.post("/products", status_code=201)
def create_product(body: ProductCreate, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    if db.query(Product).filter(Product.sku == body.sku.strip()).first():
        raise HTTPException(status_code=400, detail="کد محصول (SKU) تکراری است.")
    if body.barcode and db.query(Product).filter(Product.barcode == body.barcode.strip()).first():
        raise HTTPException(status_code=400, detail="این بارکد قبلاً برای محصول دیگری ثبت شده است.")

    store = db.query(StoreSetting).first()
    rate = int(store.gold_rate_18k) if store else 5500000
    computed_sale = body.sale_price
    if body.use_live_gold_price and computed_sale <= 0 and body.weight_gram > 0:
        computed_sale = int(
            calculate_jewelry_pricing(
                weight_gram=body.weight_gram,
                stone_weight_gram=body.stone_weight_gram,
                purity=body.purity,
                gold_rate_18k=rate,
                ojrat_type=body.ojrat_type,
                ojrat_value=body.ojrat_value,
                profit_percent=body.profit_percent,
                apply_tax=False,
            )["unit_price"]
        )

    p = Product(
        sku=body.sku.strip(),
        barcode=body.barcode.strip() if body.barcode else None,
        name=body.name.strip(),
        category_id=body.category_id,
        brand_id=body.brand_id,
        purity=body.purity,
        weight_gram=body.weight_gram,
        stone_weight_gram=body.stone_weight_gram,
        ojrat_type=body.ojrat_type.upper(),
        ojrat_value=body.ojrat_value,
        profit_percent=body.profit_percent,
        use_live_gold_price=body.use_live_gold_price,
        purchase_price=body.purchase_price,
        sale_price=computed_sale,
        discount_percent=body.discount_percent,
        special_offer=body.special_offer,
        min_stock=body.min_stock,
        total_stock=body.initial_stock,
        unit=body.unit,
        description=body.description,
        show_in_storefront=body.show_in_storefront,
    )
    db.add(p)
    db.flush()

    wh_id = body.warehouse_id
    if not wh_id:
        wh = db.query(Warehouse).filter(Warehouse.is_default == True).first() or db.query(Warehouse).first()
        wh_id = wh.id if wh else None
    if wh_id and body.initial_stock != 0:
        db.add(WarehouseStock(warehouse_id=wh_id, product_id=p.id, quantity=body.initial_stock))
        db.add(
            StockMovement(
                product_id=p.id,
                warehouse_id=wh_id,
                movement_type="IN",
                quantity=body.initial_stock,
                balance_after=body.initial_stock,
                reference_type="INITIAL",
                note="موجودی اولیه",
                created_by=auth.user.id,
            )
        )
    emit_sync_event(db, "product", p.id, "UPSERT", {"sku": p.sku, "name": p.name, "sale_price": p.sale_price, "total_stock": p.total_stock}, auth.device_uuid, auth.user.id)
    record_audit(db, "PRODUCT_CREATED", "product", str(p.id), {"sku": p.sku}, auth=auth)
    db.commit()
    db.refresh(p)
    return _serialize_product(p, rate)


@router.patch("/products/{product_id}")
def update_product(product_id: int, body: ProductUpdate, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    p = db.query(Product).filter(Product.id == product_id).first()
    if not p:
        raise HTTPException(status_code=404, detail="محصول یافت نشد.")
    data = body.model_dump(exclude_unset=True)
    if "barcode" in data and data["barcode"]:
        dup = db.query(Product).filter(Product.barcode == data["barcode"], Product.id != product_id).first()
        if dup:
            raise HTTPException(status_code=400, detail="بارکد تکراری است.")
    for k, v in data.items():
        setattr(p, k, v)
    p.version += 1
    emit_sync_event(db, "product", p.id, "UPSERT", {"sku": p.sku, "sale_price": p.sale_price, "total_stock": p.total_stock, "version": p.version}, auth.device_uuid, auth.user.id)
    record_audit(db, "PRODUCT_UPDATED", "product", str(p.id), data, auth=auth)
    db.commit()
    db.refresh(p)
    store = db.query(StoreSetting).first()
    return _serialize_product(p, int(store.gold_rate_18k) if store else 5500000)


@router.post("/products/{product_id}/image")
async def upload_product_image(
    product_id: int,
    file: UploadFile = File(...),
    is_primary: bool = Form(default=True),
    auth: AuthContext = Depends(require_permission("inventory.write")),
    db: Session = Depends(get_db),
):
    p = db.query(Product).filter(Product.id == product_id).first()
    if not p:
        raise HTTPException(status_code=404, detail="محصول یافت نشد.")
    ext = Path(file.filename or "image.png").suffix.lower()
    if ext not in (".png", ".jpg", ".jpeg", ".webp"):
        raise HTTPException(status_code=400, detail="فرمت تصویر باید PNG، JPG یا WEBP باشد.")
    raw = await file.read()
    sha = hashlib.sha256(raw).hexdigest()
    target = settings.UPLOAD_DIR / "products"
    target.mkdir(parents=True, exist_ok=True)
    fname = f"prod_{product_id}_{uuid.uuid4().hex[:8]}{ext}"
    (target / fname).write_bytes(raw)
    url = f"/uploads/products/{fname}"
    if is_primary:
        p.image_url = url
        db.query(ProductImage).filter(ProductImage.product_id == product_id).update({"is_primary": False})
    db.add(ProductImage(product_id=product_id, file_path=url, is_primary=is_primary, sha256=sha))
    p.version += 1
    emit_sync_event(db, "product", p.id, "UPSERT", {"image_url": p.image_url}, auth.device_uuid, auth.user.id)
    db.commit()
    return {"image_url": url}


@router.post("/inventory/movements")
def create_stock_movement(body: StockMoveBody, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    p = db.query(Product).filter(Product.id == body.product_id).first()
    if not p:
        raise HTTPException(status_code=404, detail="محصول یافت نشد.")
    if body.quantity <= 0:
        raise HTTPException(status_code=400, detail="مقدار جابه‌جایی باید بزرگ‌تر از صفر باشد.")
    mt = body.movement_type.upper()

    ws = db.query(WarehouseStock).filter(WarehouseStock.warehouse_id == body.warehouse_id, WarehouseStock.product_id == p.id).first()
    if not ws:
        ws = WarehouseStock(warehouse_id=body.warehouse_id, product_id=p.id, quantity=0.0)
        db.add(ws)
        db.flush()

    if mt == "TRANSFER":
        if not body.target_warehouse_id or body.target_warehouse_id == body.warehouse_id:
            raise HTTPException(status_code=400, detail="انبار مقصد باید متفاوت از انبار مبدأ باشد.")
        ws.quantity -= body.quantity
        tws = db.query(WarehouseStock).filter(WarehouseStock.warehouse_id == body.target_warehouse_id, WarehouseStock.product_id == p.id).first()
        if not tws:
            tws = WarehouseStock(warehouse_id=body.target_warehouse_id, product_id=p.id, quantity=0.0)
            db.add(tws)
            db.flush()
        tws.quantity += body.quantity
        delta = 0.0
    elif mt in ("IN", "RETURN"):
        ws.quantity += body.quantity
        delta = body.quantity
    elif mt == "OUT":
        ws.quantity -= body.quantity
        delta = -body.quantity
    elif mt == "ADJUST":
        delta = body.quantity - float(ws.quantity)
        ws.quantity = body.quantity
    else:
        raise HTTPException(status_code=400, detail="نوع حرکت انبار نامعتبر است.")

    p.total_stock = round(float(p.total_stock) + delta, 3)
    p.version += 1
    mv = StockMovement(
        product_id=p.id,
        warehouse_id=body.warehouse_id,
        target_warehouse_id=body.target_warehouse_id,
        movement_type=mt,
        quantity=body.quantity if mt == "TRANSFER" else delta,
        balance_after=p.total_stock,
        reference_type="MANUAL",
        note=body.note,
        created_by=auth.user.id,
    )
    db.add(mv)
    emit_sync_event(db, "inventory", p.id, "UPSERT", {"total_stock": p.total_stock}, auth.device_uuid, auth.user.id)
    db.commit()
    return {"product_id": p.id, "total_stock": p.total_stock, "movement_id": mv.id}


@router.get("/inventory/movements")
def list_stock_movements(
    product_id: Optional[int] = None,
    limit: int = 100,
    auth: AuthContext = Depends(require_permission("inventory.view")),
    db: Session = Depends(get_db),
):
    q = db.query(StockMovement)
    if product_id:
        q = q.filter(StockMovement.product_id == product_id)
    rows = q.order_by(StockMovement.id.desc()).limit(min(limit, 500)).all()
    products = {p.id: p.name for p in db.query(Product).all()}
    warehouses = {w.id: w.name for w in db.query(Warehouse).all()}
    return [
        {
            "id": r.id,
            "product_id": r.product_id,
            "product_name": products.get(r.product_id, ""),
            "warehouse_name": warehouses.get(r.warehouse_id, ""),
            "target_warehouse_name": warehouses.get(r.target_warehouse_id, "") if r.target_warehouse_id else None,
            "movement_type": r.movement_type,
            "quantity": r.quantity,
            "balance_after": r.balance_after,
            "note": r.note,
            "created_at": r.created_at.isoformat() if r.created_at else None,
        }
        for r in rows
    ]


# ── Excel Import Workflow ─────────────────────────────────────────────────────
@router.get("/excel/template")
def download_excel_template():
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.title = "ONYX Inventory"
    ws.sheet_view.rightToLeft = True
    headers = ["نام محصول", "کد محصول", "بارکد", "دسته‌بندی", "برند", "عیار", "وزن (گرم)", "قیمت خرید", "قیمت فروش", "تعداد موجودی", "حداقل موجودی", "توضیحات", "تصویر"]
    ws.append(headers)
    buf = io.BytesIO()
    wb.save(buf)
    buf.seek(0)
    return StreamingResponse(
        buf,
        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        headers={"Content-Disposition": 'attachment; filename="onyx_inventory_template.xlsx"'},
    )


@router.post("/excel/upload")
async def upload_excel_for_preview(
    file: UploadFile = File(...),
    warehouse_id: Optional[int] = Form(default=None),
    auth: AuthContext = Depends(require_permission("inventory.import")),
    db: Session = Depends(get_db),
):
    raw = await file.read()
    try:
        job = analyze_excel_upload(db, file.filename or "import.xlsx", raw, warehouse_id, auth.user.id)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    record_audit(db, "EXCEL_ANALYZED", "excel_job", str(job.id), {"filename": job.filename}, auth=auth)
    db.commit()
    return {
        "job_id": job.id,
        "filename": job.filename,
        "status": job.status,
        "summary": job.summary_json,
        "rows": job.staged_rows,
        "errors": job.errors_json,
    }


@router.get("/excel/jobs")
def list_excel_jobs(auth: AuthContext = Depends(require_permission("inventory.import")), db: Session = Depends(get_db)):
    jobs = db.query(ExcelImportJob).order_by(ExcelImportJob.id.desc()).limit(50).all()
    return [
        {
            "id": j.id,
            "filename": j.filename,
            "status": j.status,
            "summary": j.summary_json,
            "created_at": j.created_at.isoformat() if j.created_at else None,
            "committed_at": j.committed_at.isoformat() if j.committed_at else None,
        }
        for j in jobs
    ]


@router.post("/excel/jobs/{job_id}/commit")
def commit_excel_import(
    job_id: int,
    body: ExcelCommitBody,
    auth: AuthContext = Depends(require_permission("inventory.import")),
    db: Session = Depends(get_db),
):
    job = db.query(ExcelImportJob).filter(ExcelImportJob.id == job_id).first()
    if not job:
        raise HTTPException(status_code=404, detail="فایل اکسل موردنظر یافت نشد.")
    try:
        result = commit_excel_job(db, job, body.rows, auth.user.id, auth.device_uuid)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    record_audit(db, "EXCEL_COMMITTED", "excel_job", str(job.id), result, auth=auth)
    db.commit()
    return result
