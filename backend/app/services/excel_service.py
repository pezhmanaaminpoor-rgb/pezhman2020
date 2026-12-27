import hashlib
import io
import re
import uuid
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import openpyxl
from PIL import Image
from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.jalali import utcnow
from app.models.entities import (
    Brand,
    Category,
    ExcelImportJob,
    Product,
    ProductImage,
    StockMovement,
    Warehouse,
    WarehouseStock,
)
from app.services.sync_service import emit_sync_event

# Header alias mapping (Persian + English)
FIELD_ALIASES: Dict[str, List[str]] = {
    "name": ["نام محصول", "نام کالا", "نام", "عنوان", "شرح کالا", "product name", "name", "title", "item"],
    "sku": ["کد محصول", "کد کالا", "کد اختصاصی", "sku", "code", "product code", "item code"],
    "barcode": ["بارکد", "کد بارکد", "qrcode", "barcode", "ean", "upc"],
    "purchase_price": ["قیمت خرید", "فی خرید", "بهای تمام شده", "purchase price", "buy price", "cost"],
    "sale_price": ["قیمت فروش", "فی فروش", "قیمت", "مبلغ فروش", "sale price", "sell price", "price"],
    "stock": ["تعداد موجودی", "موجودی", "تعداد", "مقدار", "stock", "qty", "quantity", "count"],
    "min_stock": ["حداقل موجودی", "حداقل مجاز", "نقطه سفارش", "min stock", "minimum stock"],
    "category": ["دسته‌بندی", "دسته بندی", "دسته", "گروه کالا", "category", "group"],
    "brand": ["برند", "مارک", "سازنده", "brand"],
    "weight_gram": ["وزن", "وزن گرم", "وزن (گرم)", "weight", "gram"],
    "purity": ["عیار", "خلوص", "purity", "karat", "carat"],
    "unit": ["واحد", "واحد شمارش", "unit"],
    "description": ["توضیحات", "شرح", "یادداشت", "description", "notes"],
}

SUPPORTED_IMAGE_EXT = {".png", ".jpg", ".jpeg", ".webp", ".bmp", ".gif"}


def _normalize_text(val: Any) -> str:
    if val is None:
        return ""
    s = str(val).strip()
    # Normalize Persian/Arabic characters
    s = s.replace("ي", "ی").replace("ك", "ک").replace("\u200c", " ")
    s = re.sub(r"\s+", " ", s)
    return s.strip()


def _normalize_digits(s: str) -> str:
    trans = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")
    return s.translate(trans)


def _to_number(val: Any, default: float = 0.0) -> float:
    if val is None or val == "":
        return default
    if isinstance(val, (int, float)):
        return float(val)
    s = _normalize_digits(str(val)).replace(",", "").replace("،", "").replace(" ", "")
    s = re.sub(r"[^\d.\-]", "", s)
    if not s or s in ("-", "."):
        return default
    try:
        return float(s)
    except ValueError:
        return default


def _detect_column_mapping(headers: List[str]) -> Dict[int, str]:
    mapping: Dict[int, str] = {}
    used_fields = set()
    for idx, h in enumerate(headers):
        norm = _normalize_text(h).lower()
        if not norm:
            continue
        matched_field = None
        # Exact match first
        for field, aliases in FIELD_ALIASES.items():
            if field in used_fields:
                continue
            if any(norm == _normalize_text(a).lower() for a in aliases):
                matched_field = field
                break
        # Substring fallback
        if not matched_field:
            for field, aliases in FIELD_ALIASES.items():
                if field in used_fields:
                    continue
                if any(_normalize_text(a).lower() in norm for a in aliases):
                    matched_field = field
                    break
        if matched_field:
            mapping[idx] = matched_field
            used_fields.add(matched_field)
    return mapping


def _save_extracted_image(raw_bytes: bytes, prefix: str = "xl") -> Tuple[str, str]:
    """Saves image bytes to UPLOAD_DIR/excel and returns (public_url, sha256)."""
    digest = hashlib.sha256(raw_bytes).hexdigest()
    target_dir = settings.UPLOAD_DIR / "excel"
    target_dir.mkdir(parents=True, exist_ok=True)
    try:
        im = Image.open(io.BytesIO(raw_bytes))
        fmt = (im.format or "PNG").lower()
        ext = ".jpg" if fmt in ("jpeg", "jpg") else ".png"
        if ext == ".jpg" and im.mode in ("RGBA", "P"):
            im = im.convert("RGB")
        filename = f"{prefix}_{digest[:14]}_{uuid.uuid4().hex[:6]}{ext}"
        out_path = target_dir / filename
        im.save(out_path, quality=92 if ext == ".jpg" else None)
    except Exception:
        filename = f"{prefix}_{digest[:14]}_{uuid.uuid4().hex[:6]}.bin"
        out_path = target_dir / filename
        out_path.write_bytes(raw_bytes)
    return f"/uploads/excel/{filename}", digest


def _extract_xlsx_images_by_row(file_bytes: bytes) -> Tuple[Dict[int, List[Dict[str, Any]]], List[Dict[str, Any]]]:
    """Extracts BOTH:
      1) Floating anchored images (twoCellAnchor / oneCellAnchor in xl/drawings/drawing*.xml)
      2) Embedded in-cell images (WPS/Excel DISPIMG via xl/cellimages.xml or richData)
    Returns (images_by_excel_row_1based, unmatched_images_list).
    Strict rule: images spanning multiple rows ambiguously are flagged as AMBIGUOUS."""
    by_row: Dict[int, List[Dict[str, Any]]] = {}
    unmatched: List[Dict[str, Any]] = []

    try:
        zf = zipfile.ZipFile(io.BytesIO(file_bytes))
    except zipfile.BadZipFile:
        return by_row, unmatched

    names = set(zf.namelist())

    # 1. Floating drawings (standard Excel & openpyxl)
    drawing_files = sorted(n for n in names if re.match(r"xl/drawings/drawing\d+\.xml$", n))
    for draw_path in drawing_files:
        rel_path = str(Path(draw_path).parent / "_rels" / f"{Path(draw_path).name}.rels")
        rels: Dict[str, str] = {}
        if rel_path in names:
            try:
                rel_root = ET.fromstring(zf.read(rel_path))
                for rel in rel_root:
                    rid = rel.attrib.get("Id")
                    target = rel.attrib.get("Target", "")
                    if rid and target:
                        resolved = target.lstrip("/")
                        if target.startswith("../"):
                            resolved = "xl/" + target.replace("../", "")
                        elif not resolved.startswith("xl/"):
                            resolved = f"xl/drawings/{resolved}"
                        rels[rid] = resolved
            except ET.ParseError:
                pass

        try:
            root = ET.fromstring(zf.read(draw_path))
        except ET.ParseError:
            continue

        ns = {
            "xdr": "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing",
            "a": "http://schemas.openxmlformats.org/drawingml/2006/main",
            "r": "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
        }
        anchors = root.findall(".//xdr:twoCellAnchor", ns) + root.findall(".//xdr:oneCellAnchor", ns)
        for anchor in anchors:
            from_el = anchor.find("xdr:from", ns)
            to_el = anchor.find("xdr:to", ns)
            blip = anchor.find(".//a:blip", ns)
            if from_el is None or blip is None:
                continue
            row_el = from_el.find("xdr:row", ns)
            col_el = from_el.find("xdr:col", ns)
            if row_el is None or row_el.text is None:
                continue
            from_row = int(row_el.text) + 1  # 1-based Excel row
            from_col = int(col_el.text) if col_el is not None and col_el.text else 0
            to_row = from_row
            if to_el is not None:
                to_row_el = to_el.find("xdr:row", ns)
                if to_row_el is not None and to_row_el.text is not None:
                    to_row = int(to_row_el.text) + 1

            rid = blip.attrib.get(f"{{{ns['r']}}}embed")
            media_path = rels.get(rid or "")
            if not media_path or media_path not in names:
                continue
            ext = Path(media_path).suffix.lower()
            if ext not in SUPPORTED_IMAGE_EXT:
                continue

            raw = zf.read(media_path)
            url, sha = _save_extracted_image(raw, prefix="xl_draw")
            row_span = to_row - from_row
            status = "MATCHED" if row_span <= 1 else "AMBIGUOUS"
            info = {
                "url": url,
                "sha256": sha,
                "source": "DRAWING_ANCHOR",
                "from_row": from_row,
                "to_row": to_row,
                "col": from_col,
                "media_path": media_path,
                "match_status": status,
            }
            if status == "AMBIGUOUS":
                unmatched.append(info)
            else:
                by_row.setdefault(from_row, []).append(info)

    # 2. Check for richData / cellimages embedded images (Excel 365 Place-in-Cell / WPS)
    cellimage_xmls = [n for n in names if "cellimages" in n.lower() and n.endswith(".xml") and "_rels" not in n]
    if cellimage_xmls:
        for ci_path in cellimage_xmls:
            rel_path = str(Path(ci_path).parent / "_rels" / f"{Path(ci_path).name}.rels")
            rels = {}
            if rel_path in names:
                try:
                    rr = ET.fromstring(zf.read(rel_path))
                    for rel in rr:
                        rid = rel.attrib.get("Id")
                        target = rel.attrib.get("Target", "")
                        if rid and target:
                            resolved = target.lstrip("/")
                            if not resolved.startswith("xl/"):
                                resolved = f"xl/{resolved}"
                            rels[rid] = resolved
                except ET.ParseError:
                    pass
            try:
                ci_root = ET.fromstring(zf.read(ci_path))
                for blip in ci_root.iter():
                    if blip.tag.endswith("blip"):
                        for k, v in blip.attrib.items():
                            if k.endswith("embed") and v in rels and rels[v] in names:
                                raw = zf.read(rels[v])
                                url, sha = _save_extracted_image(raw, prefix="xl_cell")
                                unmatched.append(
                                    {
                                        "url": url,
                                        "sha256": sha,
                                        "source": "CELL_IMAGE",
                                        "media_path": rels[v],
                                        "match_status": "NEEDS_REVIEW",
                                    }
                                )
            except ET.ParseError:
                pass

    # Detect any unreferenced media files (e.g., xl/richData images)
    referenced_media = {
        img["media_path"]
        for lst in by_row.values()
        for img in lst
    } | {img["media_path"] for img in unmatched}
    for n in sorted(names):
        if n.startswith("xl/media/") and Path(n).suffix.lower() in SUPPORTED_IMAGE_EXT and n not in referenced_media:
            url, sha = _save_extracted_image(zf.read(n), prefix="xl_media")
            unmatched.append(
                {
                    "url": url,
                    "sha256": sha,
                    "source": "UNANCHORED_MEDIA",
                    "media_path": n,
                    "match_status": "NEEDS_REVIEW",
                }
            )

    return by_row, unmatched


def _parse_xls_rows(file_bytes: bytes) -> List[List[Any]]:
    import xlrd

    wb = xlrd.open_workbook(file_contents=file_bytes)
    sheet = wb.sheet_by_index(0)
    rows = []
    for r in range(sheet.nrows):
        rows.append([sheet.cell_value(r, c) for c in range(sheet.ncols)])
    return rows


def analyze_excel_upload(
    db: Session,
    filename: str,
    file_bytes: bytes,
    warehouse_id: Optional[int],
    user_id: int,
) -> ExcelImportJob:
    ext = Path(filename).suffix.lower()
    if ext not in (".xlsx", ".xls"):
        raise ValueError("فرمت فایل پشتیبانی نمی‌شود. لطفاً فایل Excel با پسوند XLSX یا XLS آپلود کنید.")

    images_by_row: Dict[int, List[Dict[str, Any]]] = {}
    unmatched_images: List[Dict[str, Any]] = []

    if ext == ".xlsx":
        wb = openpyxl.load_workbook(io.BytesIO(file_bytes), data_only=True)
        ws = wb.active
        raw_rows = [list(r) for r in ws.iter_rows(values_only=True)]
        images_by_row, unmatched_images = _extract_xlsx_images_by_row(file_bytes)
    else:
        raw_rows = _parse_xls_rows(file_bytes)

    if not raw_rows or len(raw_rows) < 2:
        raise ValueError("فایل اکسل خالی است یا ردیف محصولی ندارد.")

    # Locate header row (first non-empty row within first 5 rows)
    header_row_idx = 0
    for i in range(min(5, len(raw_rows))):
        non_empty = sum(1 for c in raw_rows[i] if _normalize_text(c))
        if non_empty >= 2:
            header_row_idx = i
            break

    headers = [_normalize_text(c) for c in raw_rows[header_row_idx]]
    col_map = _detect_column_mapping(headers)
    if not col_map:
        raise ValueError("هیچ ستون معتبری در فایل اکسل شناسایی نشد. لطفاً سرستون‌ها را بررسی کنید.")

    existing_skus = {p.sku.lower(): p for p in db.query(Product).all()}
    existing_barcodes = {p.barcode.lower(): p for p in db.query(Product).filter(Product.barcode != None).all() if p.barcode}

    staged_rows: List[Dict[str, Any]] = []
    errors: List[Dict[str, Any]] = []
    seen_skus_in_file = set()
    new_count = update_count = review_count = error_count = 0

    for offset, vals in enumerate(raw_rows[header_row_idx + 1 :]):
        excel_row_num = header_row_idx + 2 + offset  # 1-based Excel row number
        if not any(_normalize_text(v) for v in vals):
            continue

        item: Dict[str, Any] = {
            "row_number": excel_row_num,
            "name": "",
            "sku": "",
            "barcode": "",
            "purchase_price": 0,
            "sale_price": 0,
            "stock": 0.0,
            "min_stock": 1.0,
            "category": "",
            "brand": "ONYX",
            "weight_gram": 0.0,
            "purity": "18K",
            "unit": "عدد",
            "description": "",
            "image_url": None,
            "image_match_status": "NONE",
            "candidate_images": [],
            "action": "CREATE",
            "existing_product_id": None,
            "needs_review": False,
            "warnings": [],
        }

        for col_idx, field in col_map.items():
            if col_idx >= len(vals):
                continue
            val = vals[col_idx]
            if field in ("purchase_price", "sale_price"):
                item[field] = int(round(_to_number(val, 0)))
            elif field in ("stock", "min_stock", "weight_gram"):
                item[field] = round(_to_number(val, 0.0), 3)
            elif field in ("sku", "barcode"):
                item[field] = _normalize_digits(_normalize_text(val))
            else:
                item[field] = _normalize_text(val)

        if not item["name"]:
            errors.append({"row": excel_row_num, "message": "نام محصول خالی است."})
            item["warnings"].append("نام محصول خالی است")
            item["needs_review"] = True
            error_count += 1

        if not item["sku"]:
            item["sku"] = f"ONX-IMP-{excel_row_num:04d}"
            item["warnings"].append("کد محصول به صورت خودکار تولید شد")

        if item["sale_price"] < 0 or item["purchase_price"] < 0:
            errors.append({"row": excel_row_num, "message": "قیمت نمی‌تواند منفی باشد."})
            item["warnings"].append("قیمت نامعتبر")
            item["needs_review"] = True
            error_count += 1

        # Duplicate detection (within file & against DB)
        sku_key = item["sku"].lower()
        bc_key = item["barcode"].lower() if item["barcode"] else ""
        if sku_key in seen_skus_in_file:
            item["warnings"].append("کد محصول در همین فایل تکراری است")
            item["needs_review"] = True
        seen_skus_in_file.add(sku_key)

        existing = existing_skus.get(sku_key) or (existing_barcodes.get(bc_key) if bc_key else None)
        if existing:
            item["action"] = "UPDATE"
            item["existing_product_id"] = existing.id
            item["warnings"].append(f"محصول قبلاً با کد {existing.sku} ثبت شده (حالت به‌روزرسانی)")
            update_count += 1
        else:
            new_count += 1

        # Attach images strictly
        row_imgs = images_by_row.get(excel_row_num, [])
        if len(row_imgs) == 1:
            item["image_url"] = row_imgs[0]["url"]
            item["image_match_status"] = "MATCHED"
        elif len(row_imgs) > 1:
            # Multiple images anchored in one row -> primary + keep all, mark for review
            item["image_url"] = row_imgs[0]["url"]
            item["candidate_images"] = [im["url"] for im in row_imgs]
            item["image_match_status"] = "MULTIPLE_MATCHED"
            item["warnings"].append(f"{len(row_imgs)} تصویر در این ردیف یافت شد؛ تصویر اول انتخاب شد.")
            item["needs_review"] = True

        if item["needs_review"]:
            review_count += 1

        staged_rows.append(item)

    if not warehouse_id:
        wh = db.query(Warehouse).filter(Warehouse.is_default == True).first() or db.query(Warehouse).first()
        warehouse_id = wh.id if wh else None

    summary = {
        "headers": headers,
        "detected_mapping": {headers[idx]: field for idx, field in col_map.items()},
        "total_rows": len(staged_rows),
        "new_products": new_count,
        "updates": update_count,
        "needs_review": review_count,
        "errors": error_count,
        "images_matched": sum(1 for r in staged_rows if r["image_match_status"] in ("MATCHED", "MULTIPLE_MATCHED")),
        "unmatched_images": unmatched_images,
    }

    job = ExcelImportJob(
        filename=filename,
        status="PREVIEW",
        warehouse_id=warehouse_id,
        summary_json=summary,
        staged_rows=staged_rows,
        errors_json=errors,
        created_by=user_id,
    )
    db.add(job)
    db.commit()
    db.refresh(job)
    return job


def commit_excel_job(
    db: Session,
    job: ExcelImportJob,
    approved_rows: Optional[List[Dict[str, Any]]],
    user_id: int,
    device_uuid: Optional[str] = None,
) -> Dict[str, Any]:
    if job.status == "COMMITTED":
        raise ValueError("این عملیات ورود اکسل قبلاً نهایی شده است.")

    rows = approved_rows if approved_rows is not None else job.staged_rows
    warehouse_id = job.warehouse_id
    if not warehouse_id:
        wh = db.query(Warehouse).filter(Warehouse.is_default == True).first() or db.query(Warehouse).first()
        warehouse_id = wh.id if wh else None

    created = updated = skipped = images_linked = 0
    row_errors: List[Dict[str, Any]] = []

    for row in rows:
        action = str(row.get("action", "CREATE")).upper()
        if action == "SKIP":
            skipped += 1
            continue
        name = _normalize_text(row.get("name"))
        sku = _normalize_digits(_normalize_text(row.get("sku")))
        if not name or not sku:
            skipped += 1
            row_errors.append({"row": row.get("row_number"), "message": "نام یا کد محصول ناقص است."})
            continue

        # Category & Brand auto-create
        cat_id = None
        cat_name = _normalize_text(row.get("category"))
        if cat_name:
            cat = db.query(Category).filter(Category.name == cat_name).first()
            if not cat:
                slug = re.sub(r"[^\w\-]+", "-", cat_name.lower()).strip("-") or f"cat-{uuid.uuid4().hex[:6]}"
                cat = Category(name=cat_name, slug=slug, is_visible=True)
                db.add(cat)
                db.flush()
            cat_id = cat.id

        brand_id = None
        brand_name = _normalize_text(row.get("brand")) or "ONYX"
        br = db.query(Brand).filter(Brand.name == brand_name).first()
        if not br:
            br = Brand(name=brand_name)
            db.add(br)
            db.flush()
        brand_id = br.id

        barcode = _normalize_digits(_normalize_text(row.get("barcode"))) or None
        existing = db.query(Product).filter(Product.sku == sku).first()
        if not existing and row.get("existing_product_id"):
            existing = db.query(Product).filter(Product.id == int(row["existing_product_id"])).first()
        if not existing and barcode:
            existing = db.query(Product).filter(Product.barcode == barcode).first()

        qty = round(_to_number(row.get("stock", 0), 0.0), 3)
        purchase_price = int(round(_to_number(row.get("purchase_price", 0), 0)))
        sale_price = int(round(_to_number(row.get("sale_price", 0), 0)))
        min_stock = round(_to_number(row.get("min_stock", 1), 1.0), 3)
        weight_gram = round(_to_number(row.get("weight_gram", 0), 0.0), 3)
        image_url = row.get("image_url") or None

        if existing:
            existing.name = name
            if barcode:
                existing.barcode = barcode
            existing.category_id = cat_id or existing.category_id
            existing.brand_id = brand_id or existing.brand_id
            existing.purchase_price = purchase_price if purchase_price > 0 else existing.purchase_price
            existing.sale_price = sale_price if sale_price > 0 else existing.sale_price
            existing.min_stock = min_stock
            existing.weight_gram = weight_gram if weight_gram > 0 else existing.weight_gram
            existing.purity = _normalize_text(row.get("purity")) or existing.purity
            existing.unit = _normalize_text(row.get("unit")) or existing.unit
            existing.description = _normalize_text(row.get("description")) or existing.description
            stock_delta = qty - float(existing.total_stock)
            existing.total_stock = qty
            existing.version += 1
            if image_url:
                existing.image_url = image_url
                db.add(ProductImage(product_id=existing.id, file_path=image_url, is_primary=True, sort_order=0))
                images_linked += 1
            product = existing
            updated += 1
        else:
            product = Product(
                sku=sku,
                barcode=barcode,
                name=name,
                category_id=cat_id,
                brand_id=brand_id,
                purity=_normalize_text(row.get("purity")) or "18K",
                weight_gram=weight_gram,
                purchase_price=purchase_price,
                sale_price=sale_price,
                min_stock=min_stock,
                total_stock=qty,
                unit=_normalize_text(row.get("unit")) or "عدد",
                description=_normalize_text(row.get("description")),
                image_url=image_url,
                show_in_storefront=True,
                is_active=True,
            )
            db.add(product)
            db.flush()
            if image_url:
                db.add(ProductImage(product_id=product.id, file_path=image_url, is_primary=True, sort_order=0))
                images_linked += 1
            stock_delta = qty
            created += 1

        if warehouse_id:
            ws = (
                db.query(WarehouseStock)
                .filter(WarehouseStock.warehouse_id == warehouse_id, WarehouseStock.product_id == product.id)
                .first()
            )
            if not ws:
                ws = WarehouseStock(warehouse_id=warehouse_id, product_id=product.id, quantity=qty)
                db.add(ws)
            else:
                ws.quantity = qty
            if stock_delta != 0:
                db.add(
                    StockMovement(
                        product_id=product.id,
                        warehouse_id=warehouse_id,
                        movement_type="EXCEL_IMPORT",
                        quantity=stock_delta,
                        balance_after=qty,
                        reference_type="EXCEL_JOB",
                        reference_id=job.id,
                        note=f"ورود گروهی اکسل ({job.filename})",
                        created_by=user_id,
                    )
                )

    job.status = "COMMITTED"
    job.committed_at = utcnow()
    result = {
        "job_id": job.id,
        "created": created,
        "updated": updated,
        "skipped": skipped,
        "images_linked": images_linked,
        "errors": row_errors,
    }
    job.summary_json = {**(job.summary_json or {}), "commit_result": result}
    emit_sync_event(
        db,
        entity_type="inventory",
        entity_id=f"excel-{job.id}",
        operation="UPSERT",
        payload={"created": created, "updated": updated, "images_linked": images_linked},
        device_uuid=device_uuid,
        user_id=user_id,
    )
    db.commit()
    return result
