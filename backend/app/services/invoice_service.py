import io
import secrets
import uuid
from datetime import timezone
from typing import Any, Dict, List, Optional

import qrcode
from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.jalali import to_jalali_date, to_jalali_datetime, utcnow
from app.core.security import get_invoice_signer
from app.models.entities import (
    Customer,
    Device,
    GoldLedgerMovement,
    Invoice,
    InvoiceItem,
    InvoiceVersion,
    Product,
    StockMovement,
    StoreSetting,
    User,
    Warehouse,
    WarehouseStock,
)
from app.services.accounting_service import get_account_by_code, post_journal_entry
from app.services.gold_service import calculate_jewelry_pricing, to_18k_equivalent
from app.services.sync_service import emit_sync_event


def _next_invoice_number(db: Session, invoice_type: str) -> str:
    store = db.query(StoreSetting).first()
    prefix = store.invoice_prefix if store and store.invoice_prefix else "ONX"
    type_tag = {
        "SALE": "SL",
        "PROFORMA": "PF",
        "PURCHASE": "PR",
        "RETURN": "RT",
    }.get(invoice_type, "IN")
    count = db.query(Invoice).count() + 1
    candidate = f"{prefix}-{type_tag}-{count:06d}"
    while db.query(Invoice).filter(Invoice.invoice_number == candidate).first():
        count += 1
        candidate = f"{prefix}-{type_tag}-{count:06d}"
    return candidate


def _format_canonical_ts(dt) -> str:
    if not dt:
        return ""
    if dt.tzinfo is not None:
        dt = dt.astimezone(timezone.utc).replace(tzinfo=None)
    return dt.replace(microsecond=0).isoformat() + "Z"


def _build_canonical_payload(inv: Invoice, items: List[InvoiceItem]) -> Dict[str, Any]:
    return {
        "invoice_uid": inv.invoice_uid,
        "invoice_number": inv.invoice_number,
        "invoice_type": inv.invoice_type,
        "is_official": inv.is_official,
        "status": inv.status,
        "version_no": inv.version_no,
        "issued_at": _format_canonical_ts(inv.issued_at),
        "jalali_datetime": inv.jalali_datetime,
        "issuer_user_id": inv.issuer_user_id,
        "issuer_name": inv.issuer_name,
        "customer_snapshot": inv.customer_snapshot or {},
        "gold_rate_18k": int(inv.gold_rate_18k),
        "trade_in_weight_gram": round(float(inv.trade_in_weight_gram), 3),
        "trade_in_amount": int(inv.trade_in_amount),
        "subtotal": int(inv.subtotal),
        "discount_amount": int(inv.discount_amount),
        "tax_amount": int(inv.tax_amount),
        "total_amount": int(inv.total_amount),
        "paid_amount": int(inv.paid_amount),
        "remaining_amount": int(inv.remaining_amount),
        "void_reason": inv.void_reason or "",
        "items": [
            {
                "sku": it.sku,
                "product_name": it.product_name,
                "weight_gram": round(float(it.weight_gram), 3),
                "stone_weight_gram": round(float(it.stone_weight_gram), 3),
                "purity": it.purity,
                "ojrat_amount": int(it.ojrat_amount),
                "profit_amount": int(it.profit_amount),
                "quantity": round(float(it.quantity), 3),
                "unit_price": int(it.unit_price),
                "discount_amount": int(it.discount_amount),
                "line_total": int(it.line_total),
            }
            for it in items
        ],
    }


def _sign_and_snapshot(
    db: Session,
    inv: Invoice,
    items: List[InvoiceItem],
    action: str,
    actor_user_id: int,
    reason: str = "",
) -> None:
    signer = get_invoice_signer()
    payload = _build_canonical_payload(inv, items)
    payload_hash = signer.compute_hash(payload)
    signature = signer.sign(payload_hash)
    inv.payload_hash = payload_hash
    inv.digital_signature = signature
    inv.key_id = signer.key_id
    db.add(
        InvoiceVersion(
            invoice_id=inv.id,
            version_no=inv.version_no,
            action=action,
            snapshot_json=payload,
            payload_hash=payload_hash,
            digital_signature=signature,
            reason=reason,
            actor_user_id=actor_user_id,
        )
    )


def _apply_stock_movement(
    db: Session,
    product: Product,
    warehouse_id: int,
    qty_delta: float,
    movement_type: str,
    invoice_id: int,
    user_id: int,
    note: str = "",
) -> None:
    ws = (
        db.query(WarehouseStock)
        .filter(WarehouseStock.warehouse_id == warehouse_id, WarehouseStock.product_id == product.id)
        .first()
    )
    if not ws:
        ws = WarehouseStock(warehouse_id=warehouse_id, product_id=product.id, quantity=0.0)
        db.add(ws)
        db.flush()
    ws.quantity = round(float(ws.quantity) + float(qty_delta), 3)
    product.total_stock = round(float(product.total_stock) + float(qty_delta), 3)
    product.version += 1
    db.add(
        StockMovement(
            product_id=product.id,
            warehouse_id=warehouse_id,
            movement_type=movement_type,
            quantity=float(qty_delta),
            balance_after=float(product.total_stock),
            reference_type="INVOICE",
            reference_id=invoice_id,
            note=note,
            created_by=user_id,
        )
    )


def _post_invoice_journal(
    db: Session,
    inv: Invoice,
    payment_account_code: str,
    user_id: int,
) -> Optional[int]:
    if inv.invoice_type == "PROFORMA" or (inv.total_amount <= 0 and inv.trade_in_amount <= 0):
        return None
    cash_acc = get_account_by_code(db, payment_account_code)
    bank_acc = get_account_by_code(db, "102")
    ar_acc = get_account_by_code(db, "103")
    inv_gold_acc = get_account_by_code(db, "104")
    ap_acc = get_account_by_code(db, "201")
    rev_acc = get_account_by_code(db, "401")
    ret_acc = get_account_by_code(db, "403")
    tax_acc = get_account_by_code(db, "203")
    cogs_acc = get_account_by_code(db, "501")

    lines = []
    if inv.invoice_type == "SALE":
        if inv.cash_paid > 0 and inv.card_paid > 0:
            lines.append({"account_id": cash_acc.id, "debit": inv.cash_paid, "credit": 0, "description": f"دریافت نقدی {inv.invoice_number}"})
            lines.append({"account_id": bank_acc.id, "debit": inv.card_paid, "credit": 0, "description": f"دریافت کارتخوان/بانکی {inv.invoice_number}"})
        elif inv.paid_amount > 0:
            target_acc = bank_acc if inv.payment_method in ("CARD", "BANK") else cash_acc
            lines.append({"account_id": target_acc.id, "debit": inv.paid_amount, "credit": 0, "description": f"دریافت فاکتور {inv.invoice_number}"})

        if inv.trade_in_amount > 0:
            lines.append({"account_id": inv_gold_acc.id, "debit": inv.trade_in_amount, "credit": 0, "description": f"طلای تعویضی فاکتور {inv.invoice_number}"})
        if inv.remaining_amount > 0:
            lines.append({"account_id": ar_acc.id, "debit": inv.remaining_amount, "credit": 0, "customer_id": inv.customer_id, "description": f"مانده فاکتور {inv.invoice_number}"})

        gross_total = inv.total_amount + inv.trade_in_amount
        net_sales = gross_total - inv.tax_amount
        if net_sales > 0:
            lines.append({"account_id": rev_acc.id, "debit": 0, "credit": net_sales, "description": f"فروش فاکتور {inv.invoice_number}"})
        if inv.tax_amount > 0:
            lines.append({"account_id": tax_acc.id, "debit": 0, "credit": inv.tax_amount, "description": f"مالیات فاکتور {inv.invoice_number}"})

    elif inv.invoice_type == "PURCHASE":
        lines.append({"account_id": cogs_acc.id, "debit": inv.total_amount, "credit": 0, "description": f"خرید فاکتور {inv.invoice_number}"})
        if inv.paid_amount > 0:
            target_acc = bank_acc if inv.payment_method in ("CARD", "BANK") else cash_acc
            lines.append({"account_id": target_acc.id, "debit": 0, "credit": inv.paid_amount, "description": f"پرداخت خرید {inv.invoice_number}"})
        if inv.remaining_amount > 0:
            lines.append({"account_id": ap_acc.id, "debit": 0, "credit": inv.remaining_amount, "customer_id": inv.customer_id, "description": f"بدهی خرید {inv.invoice_number}"})

    elif inv.invoice_type == "RETURN":
        lines.append({"account_id": ret_acc.id, "debit": inv.total_amount, "credit": 0, "description": f"برگشت از فروش {inv.invoice_number}"})
        if inv.paid_amount > 0:
            target_acc = bank_acc if inv.payment_method in ("CARD", "BANK") else cash_acc
            lines.append({"account_id": target_acc.id, "debit": 0, "credit": inv.paid_amount, "description": f"استرداد وجه {inv.invoice_number}"})
        if inv.remaining_amount > 0:
            lines.append({"account_id": ar_acc.id, "debit": 0, "credit": inv.remaining_amount, "customer_id": inv.customer_id, "description": f"کاهش بدهی مشتری {inv.invoice_number}"})

    if len(lines) >= 2:
        je = post_journal_entry(
            db,
            description=f"سند خودکار فاکتور {inv.invoice_number} ({inv.invoice_type})",
            lines=lines,
            source_type="INVOICE",
            source_id=inv.id,
            created_by=user_id,
            jalali_date=inv.jalali_datetime.split(" ")[0],
        )
        return je.id
    return None


def create_invoice(
    db: Session,
    data: Dict[str, Any],
    issuer: User,
    device_uuid: Optional[str] = None,
) -> Invoice:
    idem = data.get("idempotency_key")
    if idem:
        existing = db.query(Invoice).filter(Invoice.idempotency_key == idem).first()
        if existing:
            return existing

    invoice_type = data.get("invoice_type", "SALE").upper()
    if invoice_type not in ("SALE", "PROFORMA", "PURCHASE", "RETURN"):
        raise ValueError("نوع فاکتور نامعتبر است.")

    raw_items = data.get("items") or []
    if not raw_items:
        raise ValueError("فاکتور باید حداقل یک قلم کالا داشته باشد.")

    store = db.query(StoreSetting).first()
    active_gold_rate = int(data.get("gold_rate_18k") or (store.gold_rate_18k if store else 5500000))
    vat_on_ojrat_only = bool(
        data["vat_on_ojrat_only"] if data.get("vat_on_ojrat_only") is not None else (store.vat_on_ojrat_only if store else True)
    )
    apply_tax = bool(data.get("apply_tax", False))
    tax_rate = float(data.get("tax_rate_percent") or 0.0)
    if apply_tax and tax_rate <= 0:
        tax_rate = store.tax_rate_percent if store else 9.0

    warehouse_id = data.get("warehouse_id")
    if not warehouse_id:
        wh = db.query(Warehouse).filter(Warehouse.is_default == True).first() or db.query(Warehouse).first()
        warehouse_id = wh.id if wh else None

    customer = None
    cust_snapshot: Dict[str, Any] = {}
    if data.get("customer_id"):
        customer = db.query(Customer).filter(Customer.id == int(data["customer_id"])).first()
        if not customer:
            raise ValueError("مشتری انتخاب‌شده یافت نشد.")
        cust_snapshot = {
            "id": customer.id,
            "code": customer.code,
            "full_name": customer.full_name,
            "mobile": customer.mobile or customer.phone or "",
            "national_id": customer.national_id or "",
            "address": customer.address or "",
        }
    elif data.get("customer_name"):
        cust_snapshot = {
            "full_name": data.get("customer_name", ""),
            "mobile": data.get("customer_phone", ""),
        }

    device_id = None
    if device_uuid:
        dev = db.query(Device).filter(Device.device_uuid == device_uuid).first()
        device_id = dev.id if dev else None

    now = utcnow()
    trade_w = float(data.get("trade_in_weight_gram") or 0.0)
    trade_purity = str(data.get("trade_in_purity") or "18K")
    trade_rate = int(data.get("trade_in_price_per_gram") or 0)
    trade_amount = int(data.get("trade_in_amount") or 0)
    if trade_w > 0 and trade_amount <= 0 and trade_rate > 0:
        trade_amount = int(round(trade_w * trade_rate))

    inv = Invoice(
        invoice_uid=str(uuid.uuid4()),
        invoice_number=_next_invoice_number(db, invoice_type),
        invoice_type=invoice_type,
        is_official=bool(data.get("is_official", True)),
        status="FINAL",
        customer_id=customer.id if customer else None,
        customer_snapshot=cust_snapshot,
        warehouse_id=warehouse_id,
        issued_at=now,
        jalali_datetime=to_jalali_datetime(now),
        gold_rate_18k=active_gold_rate,
        trade_in_weight_gram=round(trade_w, 3),
        trade_in_purity=trade_purity,
        trade_in_price_per_gram=trade_rate,
        trade_in_amount=trade_amount,
        payment_method=str(data.get("payment_method") or "CASH").upper(),
        notes=data.get("notes", ""),
        version_no=1,
        payload_hash="",
        digital_signature="",
        verification_code=f"ONX-{secrets.token_hex(8).upper()}",
        key_id=get_invoice_signer().key_id,
        idempotency_key=idem or None,
        issuer_user_id=issuer.id,
        issuer_name=issuer.full_name,
        device_id=device_id,
    )
    db.add(inv)
    db.flush()

    subtotal = 0
    total_item_tax = 0
    total_18k_weight_moved = 0.0
    built_items: List[InvoiceItem] = []

    for row in raw_items:
        product = None
        if row.get("product_id"):
            product = db.query(Product).filter(Product.id == int(row["product_id"])).first()
        qty = float(row.get("quantity", 1))
        if qty <= 0:
            raise ValueError("تعداد کالا باید بزرگ‌تر از صفر باشد.")

        w_gram = float(row.get("weight_gram") if row.get("weight_gram") is not None else (product.weight_gram if product else 0.0))
        stone_gram = float(row.get("stone_weight_gram") if row.get("stone_weight_gram") is not None else (product.stone_weight_gram if product else 0.0))
        purity = row.get("purity") or (product.purity if product else "18K")
        ojrat_type = str(row.get("ojrat_type") or (product.ojrat_type if product else "PERCENT")).upper()
        ojrat_val = float(row.get("ojrat_value") if row.get("ojrat_value") is not None else (product.ojrat_value if product else 0.0))
        profit_pct = float(row.get("profit_percent") if row.get("profit_percent") is not None else (product.profit_percent if product else 0.0))
        use_formula = bool(row.get("use_gold_formula", False))

        gold_base_amt = 0
        ojrat_amt = 0
        profit_amt = 0
        item_tax = 0

        if use_formula and w_gram > 0:
            calc = calculate_jewelry_pricing(
                weight_gram=w_gram,
                stone_weight_gram=stone_gram,
                purity=purity,
                gold_rate_18k=int(row.get("gold_rate_18k") or active_gold_rate),
                ojrat_type=ojrat_type,
                ojrat_value=ojrat_val,
                profit_percent=profit_pct,
                tax_rate_percent=tax_rate,
                apply_tax=apply_tax,
                vat_on_ojrat_only=vat_on_ojrat_only,
            )
            unit_price = int(calc["unit_price"])
            gold_base_amt = int(round(int(calc["gold_base_amount"]) * qty))
            ojrat_amt = int(round(int(calc["ojrat_amount"]) * qty))
            profit_amt = int(round(int(calc["profit_amount"]) * qty))
            item_tax = int(round(int(calc["tax_amount"]) * qty))
        else:
            unit_price = int(
                row.get("unit_price")
                if row.get("unit_price") is not None
                else (product.sale_price if product else 0)
            )

        line_disc = int(row.get("discount_amount", 0) or 0)
        line_gross = int(round(qty * unit_price))
        line_total = max(0, line_gross - line_disc)
        subtotal += line_gross
        total_item_tax += item_tax
        if w_gram > 0:
            total_18k_weight_moved += to_18k_equivalent(max(0.0, w_gram - stone_gram) * qty, purity)

        item = InvoiceItem(
            invoice_id=inv.id,
            product_id=product.id if product else None,
            sku=row.get("sku") or (product.sku if product else "GOLD"),
            product_name=row.get("product_name") or (product.name if product else "محصول طلا"),
            weight_gram=w_gram,
            stone_weight_gram=stone_gram,
            purity=purity,
            ojrat_type=ojrat_type,
            ojrat_value=ojrat_val,
            ojrat_amount=ojrat_amt,
            profit_percent=profit_pct,
            profit_amount=profit_amt,
            gold_base_amount=gold_base_amt,
            tax_amount=item_tax,
            quantity=qty,
            unit_price=unit_price,
            discount_amount=line_disc,
            line_total=line_total,
        )
        db.add(item)
        built_items.append(item)

        if product and warehouse_id and invoice_type != "PROFORMA":
            delta = -qty if invoice_type == "SALE" else qty
            _apply_stock_movement(
                db,
                product,
                warehouse_id,
                delta,
                invoice_type,
                inv.id,
                issuer.id,
                note=f"فاکتور {inv.invoice_number}",
            )

    item_discounts = sum(it.discount_amount for it in built_items)
    header_discount = int(data.get("discount_amount", 0) or 0)
    discount_amount = item_discounts + header_discount
    taxable = max(0, subtotal - discount_amount)

    if total_item_tax > 0:
        tax_amount = total_item_tax
    elif apply_tax:
        tax_amount = int(round(taxable * (tax_rate / 100.0)))
    else:
        tax_amount = 0

    gross_with_tax = taxable + tax_amount
    total_amount = max(0, gross_with_tax - trade_amount)

    cash_paid = int(data.get("cash_paid") or 0)
    card_paid = int(data.get("card_paid") or 0)
    if cash_paid > 0 or card_paid > 0:
        paid_amount = min(total_amount, max(0, cash_paid + card_paid))
    else:
        paid_amount = int(data.get("paid_amount", total_amount) if data.get("paid_amount") is not None else 0)
        paid_amount = max(0, min(total_amount, paid_amount))
        if inv.payment_method in ("CARD", "BANK"):
            card_paid = paid_amount
        else:
            cash_paid = paid_amount

    remaining_amount = max(0, total_amount - paid_amount)

    inv.subtotal = subtotal
    inv.discount_amount = discount_amount
    inv.tax_amount = tax_amount
    inv.total_amount = total_amount
    inv.cash_paid = cash_paid
    inv.card_paid = card_paid
    inv.paid_amount = paid_amount
    inv.remaining_amount = remaining_amount
    db.flush()

    # Gold Weight Ledger Movements (حساب وزنی طلای ۱۸ عیار)
    jdate = inv.jalali_datetime.split(" ")[0]
    if invoice_type != "PROFORMA" and total_18k_weight_moved > 0:
        sign = -1.0 if invoice_type == "SALE" else 1.0
        db.add(
            GoldLedgerMovement(
                movement_type=invoice_type,
                gross_weight_gram=round(total_18k_weight_moved, 3),
                purity="18K",
                equivalent_18k_gram=round(sign * total_18k_weight_moved, 3),
                customer_id=inv.customer_id,
                invoice_id=inv.id,
                jalali_date=jdate,
                note=f"ثبت وزن فاکتور {inv.invoice_number}",
                created_by=issuer.id,
            )
        )
    if invoice_type != "PROFORMA" and trade_w > 0:
        eq_trade = to_18k_equivalent(trade_w, trade_purity)
        db.add(
            GoldLedgerMovement(
                movement_type="TRADE_IN",
                gross_weight_gram=round(trade_w, 3),
                purity=trade_purity,
                equivalent_18k_gram=round(eq_trade, 3),
                customer_id=inv.customer_id,
                invoice_id=inv.id,
                jalali_date=jdate,
                note=f"ورود طلای تعویضی فاکتور {inv.invoice_number}",
                created_by=issuer.id,
            )
        )

    payment_account_code = data.get("payment_account_code", "101")
    je_id = _post_invoice_journal(db, inv, payment_account_code, issuer.id)
    inv.journal_entry_id = je_id

    _sign_and_snapshot(db, inv, built_items, "CREATED", issuer.id, reason="صدور اولیه فاکتور")
    emit_sync_event(
        db,
        entity_type="invoice",
        entity_id=inv.id,
        operation="UPSERT",
        payload={"invoice_number": inv.invoice_number, "total_amount": inv.total_amount, "status": inv.status},
        device_uuid=device_uuid,
        user_id=issuer.id,
    )
    db.flush()
    return inv


def void_invoice(db: Session, inv: Invoice, reason: str, actor: User, device_uuid: Optional[str] = None) -> Invoice:
    if not reason or len(reason.strip()) < 3:
        raise ValueError("ثبت دلیل رسمی برای ابطال فاکتور الزامی است.")
    if inv.status == "VOIDED":
        raise ValueError("این فاکتور قبلاً ابطال شده است.")

    if inv.warehouse_id and inv.invoice_type != "PROFORMA":
        for item in inv.items:
            if item.product_id:
                product = db.query(Product).filter(Product.id == item.product_id).first()
                if product:
                    delta = item.quantity if inv.invoice_type == "SALE" else -item.quantity
                    _apply_stock_movement(
                        db,
                        product,
                        inv.warehouse_id,
                        delta,
                        "VOID_REVERSAL",
                        inv.id,
                        actor.id,
                        note=f"ابطال فاکتور {inv.invoice_number}: {reason}",
                    )

    inv.status = "VOIDED"
    inv.void_reason = reason.strip()
    inv.voided_at = utcnow()
    inv.voided_by = actor.id
    inv.version_no += 1
    db.flush()

    _sign_and_snapshot(db, inv, inv.items, "VOIDED", actor.id, reason=reason.strip())
    emit_sync_event(
        db,
        entity_type="invoice",
        entity_id=inv.id,
        operation="VOID",
        payload={"invoice_number": inv.invoice_number, "status": "VOIDED", "reason": inv.void_reason},
        device_uuid=device_uuid,
        user_id=actor.id,
    )
    return inv


def verify_invoice_authenticity(db: Session, verification_code: str) -> Dict[str, Any]:
    inv = db.query(Invoice).filter(Invoice.verification_code == verification_code.strip()).first()
    if not inv:
        return {
            "found": False,
            "authentic": False,
            "status_fa": "فاکتور با این کد اعتبارسنجی در سامانه ثبت نشده است.",
        }

    signer = get_invoice_signer()
    recomputed_payload = _build_canonical_payload(inv, inv.items)
    recomputed_hash = signer.compute_hash(recomputed_payload)
    hash_matches = recomputed_hash == inv.payload_hash
    sig_valid = signer.verify(inv.payload_hash, inv.digital_signature)
    authentic = bool(hash_matches and sig_valid)

    status_map = {
        "FINAL": "معتبر و نهایی",
        "REVISED": "اصلاح‌شده",
        "VOIDED": "ابطال‌شده رسمی",
    }
    return {
        "found": True,
        "authentic": authentic,
        "tampered": not authentic,
        "invoice_uid": inv.invoice_uid,
        "invoice_number": inv.invoice_number,
        "invoice_type": inv.invoice_type,
        "status": inv.status,
        "status_fa": status_map.get(inv.status, inv.status),
        "void_reason": inv.void_reason,
        "jalali_datetime": inv.jalali_datetime,
        "total_amount": int(inv.total_amount),
        "paid_amount": int(inv.paid_amount),
        "remaining_amount": int(inv.remaining_amount),
        "currency": "تومان",
        "issuer_name": inv.issuer_name,
        "customer_name": (inv.customer_snapshot or {}).get("full_name", "مشتری حضوری"),
        "version_no": inv.version_no,
        "payload_hash": inv.payload_hash,
        "hash_matches": hash_matches,
        "signature_valid": sig_valid,
        "key_id": inv.key_id,
        "brand": f"{settings.BRAND_NAME} - {settings.BRAND_SUBTITLE}",
        "developer": settings.DEVELOPER_CREDIT,
        "versions": [
            {
                "version_no": v.version_no,
                "action": v.action,
                "reason": v.reason,
                "payload_hash": v.payload_hash[:16] + "...",
                "created_at": v.created_at.isoformat() if v.created_at else None,
            }
            for v in inv.versions
        ],
    }


def generate_invoice_qr_png(verification_code: str, base_url: Optional[str] = None) -> bytes:
    url = f"{(base_url or settings.PUBLIC_BASE_URL).rstrip('/')}/verify/{verification_code}"
    qr = qrcode.QRCode(version=None, error_correction=qrcode.constants.ERROR_CORRECT_H, box_size=8, border=2)
    qr.add_data(url)
    qr.make(fit=True)
    img = qr.make_image(fill_color="#080808", back_color="#F5D98A")
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()
