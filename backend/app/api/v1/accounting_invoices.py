import io
from datetime import timedelta
from typing import Any, Dict, List, Optional

import openpyxl
from fastapi import APIRouter, Depends, HTTPException, Query, Response
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field
from sqlalchemy import func, or_
from sqlalchemy.orm import Session

from app.core.deps import AuthContext, record_audit, require_permission
from app.core.jalali import jalali_to_gregorian_date, to_jalali_date, utcnow
from app.db.database import get_db
from app.models.entities import (
    Account,
    AuditLog,
    Check,
    Customer,
    Device,
    GoldLedgerMovement,
    Invoice,
    InvoiceItem,
    JournalEntry,
    JournalLine,
    Payment,
    Product,
    StoreSetting,
    StorefrontOrder,
    User,
)
from app.services.accounting_service import (
    compute_balance_sheet,
    compute_profit_and_loss,
    get_account_by_code,
    post_journal_entry,
)
from app.services.gold_service import calculate_jewelry_pricing, to_18k_equivalent
from app.services.invoice_service import (
    create_invoice,
    generate_invoice_qr_png,
    verify_invoice_authenticity,
    void_invoice,
)
from app.services.pdf_service import render_invoice_pdf
from app.services.sync_service import emit_sync_event, ws_manager

router = APIRouter(tags=["Dashboard, Accounting, CRM & Invoices"])


# ── Schemas ───────────────────────────────────────────────────────────────────
class CustomerBody(BaseModel):
    full_name: str
    phone: str = ""
    mobile: str = ""
    national_id: str = ""
    address: str = ""
    customer_group: str = "عادی"
    credit_limit: int = 0
    notes: str = ""


class AccountCreate(BaseModel):
    code: str
    name: str
    account_type: str  # ASSET, LIABILITY, EQUITY, REVENUE, EXPENSE
    parent_id: Optional[int] = None
    level: int = 2
    is_cash_bank: bool = False
    bank_account_no: str = ""


class JournalLineBody(BaseModel):
    account_id: int
    debit: int = 0
    credit: int = 0
    customer_id: Optional[int] = None
    description: str = ""


class JournalEntryCreate(BaseModel):
    description: str
    jalali_date: Optional[str] = None
    lines: List[JournalLineBody]


class PaymentCreate(BaseModel):
    direction: str  # RECEIPT, PAYMENT, EXPENSE, INCOME
    method: str = "CASH"  # CASH, BANK, CARD, CHECK
    account_id: Optional[int] = None
    counter_account_id: Optional[int] = None
    customer_id: Optional[int] = None
    invoice_id: Optional[int] = None
    amount: int = Field(gt=0)
    reference_no: str = ""
    note: str = ""


class CheckCreate(BaseModel):
    check_no: str
    sayyad_id: str = ""
    direction: str  # RECEIVED, ISSUED
    bank_name: str
    amount: int = Field(gt=0)
    due_date_jalali: str
    customer_id: Optional[int] = None
    account_id: Optional[int] = None
    note: str = ""


class CheckStatusUpdate(BaseModel):
    status: str  # PENDING, CLEARED, BOUNCED, RETURNED, CANCELLED


class InvoiceItemInput(BaseModel):
    product_id: Optional[int] = None
    sku: Optional[str] = None
    product_name: Optional[str] = None
    weight_gram: Optional[float] = None
    stone_weight_gram: Optional[float] = None
    purity: Optional[str] = "18K"
    ojrat_type: Optional[str] = None  # PERCENT, PER_GRAM, FIXED
    ojrat_value: Optional[float] = None
    profit_percent: Optional[float] = None
    gold_rate_18k: Optional[int] = None
    use_gold_formula: bool = False
    quantity: float = Field(gt=0)
    unit_price: Optional[int] = None
    discount_amount: int = 0


class InvoiceCreateBody(BaseModel):
    invoice_type: str = "SALE"  # SALE, PROFORMA, PURCHASE, RETURN
    is_official: bool = True
    customer_id: Optional[int] = None
    customer_name: Optional[str] = None
    customer_phone: Optional[str] = None
    warehouse_id: Optional[int] = None
    gold_rate_18k: Optional[int] = None
    vat_on_ojrat_only: Optional[bool] = None
    trade_in_weight_gram: float = 0.0
    trade_in_purity: str = "18K"
    trade_in_price_per_gram: int = 0
    trade_in_amount: int = 0
    discount_amount: int = 0
    apply_tax: bool = False
    tax_rate_percent: float = 0.0
    paid_amount: Optional[int] = None
    cash_paid: Optional[int] = None
    card_paid: Optional[int] = None
    payment_method: str = "CASH"
    payment_account_code: str = "101"
    notes: str = ""
    idempotency_key: Optional[str] = None
    items: List[InvoiceItemInput]


class GoldLedgerCreate(BaseModel):
    movement_type: str  # IN, OUT, PURCHASE, SETTLEMENT
    gross_weight_gram: float = Field(gt=0)
    purity: str = "18K"
    customer_id: Optional[int] = None
    note: str = ""


class GoldCalcReq(BaseModel):
    weight_gram: float
    stone_weight_gram: float = 0.0
    purity: str = "18K"
    gold_rate_18k: Optional[int] = None
    ojrat_type: str = "PERCENT"
    ojrat_value: float = 0.0
    profit_percent: float = 7.0
    apply_tax: bool = True
    tax_rate_percent: Optional[float] = None
    vat_on_ojrat_only: Optional[bool] = None


class VoidInvoiceBody(BaseModel):
    reason: str = Field(min_length=3)


# ── Dashboard ─────────────────────────────────────────────────────────────────
@router.get("/dashboard/summary")
def dashboard_summary(auth: AuthContext = Depends(require_permission("dashboard.view")), db: Session = Depends(get_db)):
    now = utcnow()
    day_ago = now - timedelta(days=1)
    week_ago = now - timedelta(days=7)
    month_ago = now - timedelta(days=30)

    sales_q = db.query(Invoice).filter(Invoice.invoice_type == "SALE", Invoice.status != "VOIDED")
    daily_sales = int(sum(i.total_amount for i in sales_q.filter(Invoice.issued_at >= day_ago).all()))
    weekly_sales = int(sum(i.total_amount for i in sales_q.filter(Invoice.issued_at >= week_ago).all()))
    monthly_sales = int(sum(i.total_amount for i in sales_q.filter(Invoice.issued_at >= month_ago).all()))
    invoice_count = db.query(Invoice).filter(Invoice.status != "VOIDED").count()

    # Sales chart last 7 days
    chart = []
    for d_off in range(6, -1, -1):
        start = (now - timedelta(days=d_off)).replace(hour=0, minute=0, second=0, microsecond=0)
        end = start + timedelta(days=1)
        day_total = int(
            sum(
                i.total_amount
                for i in sales_q.filter(Invoice.issued_at >= start, Invoice.issued_at < end).all()
            )
        )
        chart.append({"date": to_jalali_date(start), "amount": day_total})

    pnl = compute_profit_and_loss(db)
    products = db.query(Product).filter(Product.is_active == True).all()
    total_stock_qty = round(sum(float(p.total_stock) for p in products), 2)
    inventory_value = int(sum(float(p.total_stock) * int(p.purchase_price or p.sale_price) for p in products))
    low_stock_items = [
        {"id": p.id, "sku": p.sku, "name": p.name, "total_stock": p.total_stock, "min_stock": p.min_stock}
        for p in products
        if p.total_stock <= p.min_stock
    ][:10]

    customers = db.query(Customer).all()
    total_debtors = int(sum(c.balance for c in customers if c.balance > 0))
    total_creditors = int(sum(abs(c.balance) for c in customers if c.balance < 0))

    top_rows = (
        db.query(
            InvoiceItem.product_name,
            InvoiceItem.sku,
            func.sum(InvoiceItem.quantity).label("qty"),
            func.sum(InvoiceItem.line_total).label("rev"),
        )
        .join(Invoice, Invoice.id == InvoiceItem.invoice_id)
        .filter(Invoice.invoice_type == "SALE", Invoice.status != "VOIDED")
        .group_by(InvoiceItem.product_name, InvoiceItem.sku)
        .order_by(func.sum(InvoiceItem.line_total).desc())
        .limit(5)
        .all()
    )

    devices = db.query(Device).all()
    recent_logs = db.query(AuditLog).order_by(AuditLog.id.desc()).limit(10).all()
    store = db.query(StoreSetting).first()
    inv_gold_weight = round(
        sum(max(0.0, float(p.weight_gram) - float(p.stone_weight_gram)) * float(p.total_stock) for p in products), 3
    )
    vault_18k_balance = round(
        sum(float(m.equivalent_18k_gram) for m in db.query(GoldLedgerMovement).all()), 3
    )
    pending_checks_count = db.query(Check).filter(Check.status == "PENDING").count()
    pending_orders_count = db.query(StorefrontOrder).filter(StorefrontOrder.status == "NEW").count()

    return {
        "jalali_today": to_jalali_date(now),
        "sales": {"daily": daily_sales, "weekly": weekly_sales, "monthly": monthly_sales},
        "finance": {
            "total_revenue": pnl["total_revenue"],
            "total_expense": pnl["total_expense"],
            "net_profit": pnl["net_profit"],
            "total_debtors": total_debtors,
            "total_creditors": total_creditors,
        },
        "inventory": {
            "product_count": len(products),
            "total_stock_qty": total_stock_qty,
            "inventory_value": inventory_value,
            "low_stock_count": len(low_stock_items),
            "low_stock_items": low_stock_items,
            "total_gold_weight_gram": inv_gold_weight,
        },
        "gold": {
            "gold_rate_18k": int(store.gold_rate_18k) if store else 5500000,
            "mazaneh_rate": int(store.mazaneh_rate) if store else 23824900,
            "vault_18k_balance_gram": vault_18k_balance,
            "pending_checks_count": pending_checks_count,
            "pending_orders_count": pending_orders_count,
        },
        "invoice_count": invoice_count,
        "sales_chart": chart,
        "top_products": [{"name": r[0], "sku": r[1], "qty": float(r[2] or 0), "revenue": int(r[3] or 0)} for r in top_rows],
        "devices": {
            "total": len(devices),
            "authorized": sum(1 for d in devices if d.is_authorized and not d.is_revoked),
            "ws_connected": len(ws_manager.active),
        },
        "recent_activity": [
            {"id": l.id, "username": l.username, "action": l.action, "entity_type": l.entity_type, "created_at": l.created_at.isoformat() if l.created_at else None}
            for l in recent_logs
        ],
    }


# ── Customers (CRM) ───────────────────────────────────────────────────────────
@router.get("/customers")
def list_customers(
    q: str = Query(default=""),
    debtors_only: bool = False,
    auth: AuthContext = Depends(require_permission("customer.view")),
    db: Session = Depends(get_db),
):
    query = db.query(Customer).filter(Customer.is_active == True)
    if q.strip():
        like = f"%{q.strip()}%"
        query = query.filter(or_(Customer.full_name.ilike(like), Customer.mobile.ilike(like), Customer.code.ilike(like)))
    if debtors_only:
        query = query.filter(Customer.balance > 0)
    rows = query.order_by(Customer.id.desc()).all()
    return [
        {
            "id": c.id,
            "code": c.code,
            "full_name": c.full_name,
            "phone": c.phone,
            "mobile": c.mobile,
            "national_id": c.national_id,
            "address": c.address,
            "customer_group": c.customer_group,
            "credit_limit": int(c.credit_limit),
            "balance": int(c.balance),
            "gold_balance_gram": round(float(c.gold_balance_gram), 3),
            "notes": c.notes,
        }
        for c in rows
    ]


@router.post("/customers", status_code=201)
def create_customer(body: CustomerBody, auth: AuthContext = Depends(require_permission("customer.write")), db: Session = Depends(get_db)):
    seq = db.query(Customer).count() + 1
    code = f"CUS-{seq:05d}"
    while db.query(Customer).filter(Customer.code == code).first():
        seq += 1
        code = f"CUS-{seq:05d}"
    c = Customer(code=code, **body.model_dump())
    db.add(c)
    db.flush()
    emit_sync_event(db, "customer", c.id, "UPSERT", {"code": c.code, "full_name": c.full_name}, auth.device_uuid, auth.user.id)
    db.commit()
    db.refresh(c)
    return {"id": c.id, "code": c.code, "full_name": c.full_name, "balance": int(c.balance), "gold_balance_gram": float(c.gold_balance_gram)}


@router.get("/customers/{customer_id}/statement")
def customer_statement(customer_id: int, auth: AuthContext = Depends(require_permission("customer.view")), db: Session = Depends(get_db)):
    c = db.query(Customer).filter(Customer.id == customer_id).first()
    if not c:
        raise HTTPException(status_code=404, detail="مشتری یافت نشد.")
    invs = db.query(Invoice).filter(Invoice.customer_id == customer_id).order_by(Invoice.id.desc()).all()
    lines = (
        db.query(JournalLine)
        .join(JournalEntry, JournalEntry.id == JournalLine.entry_id)
        .filter(JournalLine.customer_id == customer_id)
        .order_by(JournalLine.id.asc())
        .all()
    )
    return {
        "customer": {
            "id": c.id,
            "code": c.code,
            "full_name": c.full_name,
            "mobile": c.mobile or "",
            "balance": int(c.balance),
            "gold_balance_gram": round(float(c.gold_balance_gram), 3),
            "credit_limit": int(c.credit_limit),
        },
        "invoices": [{"id": i.id, "invoice_number": i.invoice_number, "jalali_datetime": i.jalali_datetime, "total_amount": int(i.total_amount), "status": i.status} for i in invs],
        "ledger": [
            {
                "entry_no": l.entry.entry_no,
                "jalali_date": l.entry.jalali_date,
                "description": l.description or l.entry.description,
                "debit": int(l.debit),
                "credit": int(l.credit),
            }
            for l in lines
        ],
    }


# ── Double-Entry Accounting ───────────────────────────────────────────────────
@router.get("/accounting/accounts")
def list_accounts(auth: AuthContext = Depends(require_permission("accounting.view")), db: Session = Depends(get_db)):
    accs = db.query(Account).order_by(Account.code).all()
    return [
        {
            "id": a.id,
            "code": a.code,
            "name": a.name,
            "account_type": a.account_type,
            "parent_id": a.parent_id,
            "level": a.level,
            "is_cash_bank": a.is_cash_bank,
            "bank_account_no": a.bank_account_no,
            "balance": int(a.balance),
        }
        for a in accs
    ]


@router.post("/accounting/accounts", status_code=201)
def create_account(body: AccountCreate, auth: AuthContext = Depends(require_permission("accounting.write")), db: Session = Depends(get_db)):
    if db.query(Account).filter(Account.code == body.code.strip()).first():
        raise HTTPException(status_code=400, detail="کد حساب تکراری است.")
    a = Account(**body.model_dump())
    db.add(a)
    db.commit()
    db.refresh(a)
    return {"id": a.id, "code": a.code, "name": a.name}


@router.get("/accounting/journal")
def list_journal_entries(
    account_id: Optional[int] = None,
    limit: int = 100,
    auth: AuthContext = Depends(require_permission("accounting.view")),
    db: Session = Depends(get_db),
):
    q = db.query(JournalEntry)
    if account_id:
        q = q.join(JournalLine).filter(JournalLine.account_id == account_id).distinct()
    entries = q.order_by(JournalEntry.id.desc()).limit(min(limit, 500)).all()
    return [
        {
            "id": e.id,
            "entry_no": e.entry_no,
            "jalali_date": e.jalali_date,
            "description": e.description,
            "source_type": e.source_type,
            "total_debit": int(e.total_debit),
            "total_credit": int(e.total_credit),
            "status": e.status,
            "lines": [
                {
                    "account_id": l.account_id,
                    "account_code": l.account.code,
                    "account_name": l.account.name,
                    "debit": int(l.debit),
                    "credit": int(l.credit),
                    "description": l.description,
                }
                for l in e.lines
            ],
        }
        for e in entries
    ]


@router.post("/accounting/journal", status_code=201)
def create_journal_entry(body: JournalEntryCreate, auth: AuthContext = Depends(require_permission("accounting.write")), db: Session = Depends(get_db)):
    try:
        je = post_journal_entry(
            db,
            description=body.description,
            lines=[l.model_dump() for l in body.lines],
            source_type="MANUAL",
            created_by=auth.user.id,
            jalali_date=body.jalali_date,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    record_audit(db, "JOURNAL_POSTED", "journal", str(je.id), {"entry_no": je.entry_no}, auth=auth)
    db.commit()
    return {"id": je.id, "entry_no": je.entry_no, "total_debit": int(je.total_debit), "total_credit": int(je.total_credit)}


@router.get("/accounting/payments")
def list_payments(auth: AuthContext = Depends(require_permission("accounting.view")), db: Session = Depends(get_db)):
    rows = db.query(Payment).order_by(Payment.id.desc()).limit(200).all()
    accs = {a.id: a.name for a in db.query(Account).all()}
    custs = {c.id: c.full_name for c in db.query(Customer).all()}
    return [
        {
            "id": p.id,
            "payment_no": p.payment_no,
            "direction": p.direction,
            "method": p.method,
            "account_name": accs.get(p.account_id, ""),
            "customer_name": custs.get(p.customer_id, "") if p.customer_id else "",
            "amount": int(p.amount),
            "reference_no": p.reference_no,
            "jalali_date": p.jalali_date,
            "note": p.note,
        }
        for p in rows
    ]


@router.post("/accounting/payments", status_code=201)
def create_payment(body: PaymentCreate, auth: AuthContext = Depends(require_permission("accounting.write")), db: Session = Depends(get_db)):
    direction = body.direction.upper()
    cash_acc = db.query(Account).filter(Account.id == body.account_id).first() if body.account_id else get_account_by_code(db, "101" if body.method == "CASH" else "102")
    if not cash_acc:
        raise HTTPException(status_code=400, detail="حساب صندوق یا بانک یافت نشد.")

    if body.counter_account_id:
        counter = db.query(Account).filter(Account.id == body.counter_account_id).first()
    else:
        code_map = {"RECEIPT": "103", "PAYMENT": "201", "EXPENSE": "502", "INCOME": "402"}
        counter = get_account_by_code(db, code_map.get(direction, "103"))

    if direction in ("RECEIPT", "INCOME"):
        lines = [
            {"account_id": cash_acc.id, "debit": body.amount, "credit": 0, "description": body.note or "دریافت وجه"},
            {"account_id": counter.id, "debit": 0, "credit": body.amount, "customer_id": body.customer_id, "description": body.note or "طرف مقابل دریافت"},
        ]
    elif direction in ("PAYMENT", "EXPENSE"):
        lines = [
            {"account_id": counter.id, "debit": body.amount, "credit": 0, "customer_id": body.customer_id, "description": body.note or "هزینه/پرداخت"},
            {"account_id": cash_acc.id, "debit": 0, "credit": body.amount, "description": body.note or "خروج وجه"},
        ]
    else:
        raise HTTPException(status_code=400, detail="نوع تراکنش مالی نامعتبر است.")

    je = post_journal_entry(db, f"تراکنش مالی ({direction}) {body.note}", lines, source_type="PAYMENT", created_by=auth.user.id)
    seq = db.query(Payment).count() + 1
    p = Payment(
        payment_no=f"PAY-{seq:06d}",
        direction=direction,
        method=body.method.upper(),
        account_id=cash_acc.id,
        counter_account_id=counter.id,
        customer_id=body.customer_id,
        invoice_id=body.invoice_id,
        amount=body.amount,
        reference_no=body.reference_no,
        jalali_date=to_jalali_date(utcnow()),
        note=body.note,
        journal_entry_id=je.id,
        created_by=auth.user.id,
    )
    db.add(p)
    db.flush()
    if body.invoice_id:
        inv = db.query(Invoice).filter(Invoice.id == body.invoice_id).first()
        if inv and direction == "RECEIPT":
            inv.paid_amount = min(inv.total_amount, inv.paid_amount + body.amount)
            inv.remaining_amount = max(0, inv.total_amount - inv.paid_amount)
    db.commit()
    return {"id": p.id, "payment_no": p.payment_no, "journal_entry_no": je.entry_no}


@router.get("/accounting/checks")
def list_checks(auth: AuthContext = Depends(require_permission("accounting.view")), db: Session = Depends(get_db)):
    rows = db.query(Check).order_by(Check.due_date_iso.asc()).all()
    custs = {c.id: c.full_name for c in db.query(Customer).all()}
    return [
        {
            "id": ch.id,
            "check_no": ch.check_no,
            "sayyad_id": ch.sayyad_id,
            "direction": ch.direction,
            "bank_name": ch.bank_name,
            "amount": int(ch.amount),
            "due_date_jalali": ch.due_date_jalali,
            "customer_name": custs.get(ch.customer_id, "") if ch.customer_id else "",
            "status": ch.status,
            "note": ch.note,
        }
        for ch in rows
    ]


@router.post("/accounting/checks", status_code=201)
def create_check(body: CheckCreate, auth: AuthContext = Depends(require_permission("accounting.write")), db: Session = Depends(get_db)):
    try:
        gdate = jalali_to_gregorian_date(body.due_date_jalali)
    except Exception:
        raise HTTPException(status_code=400, detail="فرمت تاریخ سررسید شمسی نامعتبر است (مثال: 1405/11/15).")
    ch = Check(
        check_no=body.check_no.strip(),
        sayyad_id=body.sayyad_id.strip(),
        direction=body.direction.upper(),
        bank_name=body.bank_name.strip(),
        amount=body.amount,
        due_date_jalali=body.due_date_jalali,
        due_date_iso=gdate,
        customer_id=body.customer_id,
        account_id=body.account_id,
        status="PENDING",
        note=body.note,
        created_by=auth.user.id,
    )
    db.add(ch)
    db.commit()
    db.refresh(ch)
    return {"id": ch.id, "check_no": ch.check_no, "status": ch.status}


@router.patch("/accounting/checks/{check_id}")
def update_check_status(check_id: int, body: CheckStatusUpdate, auth: AuthContext = Depends(require_permission("accounting.write")), db: Session = Depends(get_db)):
    ch = db.query(Check).filter(Check.id == check_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="چک یافت نشد.")
    old = ch.status
    ch.status = body.status.upper()
    if ch.status == "CLEARED" and old != "CLEARED":
        bank = get_account_by_code(db, "102")
        counter = get_account_by_code(db, "103" if ch.direction == "RECEIVED" else "201")
        if ch.direction == "RECEIVED":
            lines = [
                {"account_id": bank.id, "debit": ch.amount, "credit": 0, "description": f"وصول چک {ch.check_no}"},
                {"account_id": counter.id, "debit": 0, "credit": ch.amount, "customer_id": ch.customer_id, "description": f"وصول چک {ch.check_no}"},
            ]
        else:
            lines = [
                {"account_id": counter.id, "debit": ch.amount, "credit": 0, "customer_id": ch.customer_id, "description": f"پاس شدن چک {ch.check_no}"},
                {"account_id": bank.id, "debit": 0, "credit": ch.amount, "description": f"پاس شدن چک {ch.check_no}"},
            ]
        post_journal_entry(db, f"تسویه چک {ch.check_no}", lines, source_type="CHECK", source_id=ch.id, created_by=auth.user.id)
    db.commit()
    return {"id": ch.id, "status": ch.status}


@router.get("/reports/profit-loss")
def report_pnl(auth: AuthContext = Depends(require_permission("reports.view")), db: Session = Depends(get_db)):
    return compute_profit_and_loss(db)


@router.get("/reports/balance-sheet")
def report_balance_sheet(auth: AuthContext = Depends(require_permission("reports.view")), db: Session = Depends(get_db)):
    return compute_balance_sheet(db)


@router.get("/reports/export/excel")
def export_report_excel(report: str = Query(default="sales"), auth: AuthContext = Depends(require_permission("reports.export")), db: Session = Depends(get_db)):
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.sheet_view.rightToLeft = True
    if report == "inventory":
        ws.title = "موجودی انبار"
        ws.append(["کد کالا", "بارکد", "نام محصول", "عیار", "وزن (گرم)", "موجودی", "قیمت خرید", "قیمت فروش"])
        for p in db.query(Product).order_by(Product.id).all():
            ws.append([p.sku, p.barcode or "", p.name, p.purity, p.weight_gram, p.total_stock, int(p.purchase_price), int(p.sale_price)])
    elif report == "debtors":
        ws.title = "بدهکاران و بستانکاران"
        ws.append(["کد مشتری", "نام", "موبایل", "گروه", "مانده حساب (تومان)"])
        for c in db.query(Customer).order_by(Customer.balance.desc()).all():
            ws.append([c.code, c.full_name, c.mobile or "", c.customer_group, int(c.balance)])
    else:
        ws.title = "گزارش فروش و فاکتورها"
        ws.append(["شماره فاکتور", "نوع", "وضعیت", "تاریخ شمسی", "صادرکننده", "مبلغ کل (تومان)", "پرداخت‌شده", "مانده", "کد اعتبارسنجی"])
        for i in db.query(Invoice).order_by(Invoice.id.desc()).all():
            ws.append([i.invoice_number, i.invoice_type, i.status, i.jalali_datetime, i.issuer_name, int(i.total_amount), int(i.paid_amount), int(i.remaining_amount), i.verification_code])
    buf = io.BytesIO()
    wb.save(buf)
    buf.seek(0)
    return StreamingResponse(
        buf,
        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        headers={"Content-Disposition": f'attachment; filename="onyx_report_{report}.xlsx"'},
    )


# ── Smart Anti-Fraud Invoices ─────────────────────────────────────────────────
def _serialize_invoice(inv: Invoice) -> Dict[str, Any]:
    return {
        "id": inv.id,
        "invoice_uid": inv.invoice_uid,
        "invoice_number": inv.invoice_number,
        "invoice_type": inv.invoice_type,
        "is_official": inv.is_official,
        "status": inv.status,
        "customer_id": inv.customer_id,
        "customer_snapshot": inv.customer_snapshot,
        "jalali_datetime": inv.jalali_datetime,
        "gold_rate_18k": int(inv.gold_rate_18k),
        "trade_in_weight_gram": float(inv.trade_in_weight_gram),
        "trade_in_purity": inv.trade_in_purity,
        "trade_in_price_per_gram": int(inv.trade_in_price_per_gram),
        "trade_in_amount": int(inv.trade_in_amount),
        "subtotal": int(inv.subtotal),
        "discount_amount": int(inv.discount_amount),
        "tax_amount": int(inv.tax_amount),
        "total_amount": int(inv.total_amount),
        "cash_paid": int(inv.cash_paid),
        "card_paid": int(inv.card_paid),
        "payment_method": inv.payment_method,
        "paid_amount": int(inv.paid_amount),
        "remaining_amount": int(inv.remaining_amount),
        "notes": inv.notes,
        "void_reason": inv.void_reason,
        "version_no": inv.version_no,
        "payload_hash": inv.payload_hash,
        "digital_signature": inv.digital_signature,
        "verification_code": inv.verification_code,
        "key_id": inv.key_id,
        "issuer_name": inv.issuer_name,
        "items": [
            {
                "id": it.id,
                "product_id": it.product_id,
                "sku": it.sku,
                "product_name": it.product_name,
                "weight_gram": it.weight_gram,
                "stone_weight_gram": it.stone_weight_gram,
                "purity": it.purity,
                "ojrat_type": it.ojrat_type,
                "ojrat_value": it.ojrat_value,
                "ojrat_amount": int(it.ojrat_amount),
                "profit_percent": it.profit_percent,
                "profit_amount": int(it.profit_amount),
                "gold_base_amount": int(it.gold_base_amount),
                "tax_amount": int(it.tax_amount),
                "quantity": it.quantity,
                "unit_price": int(it.unit_price),
                "discount_amount": int(it.discount_amount),
                "line_total": int(it.line_total),
            }
            for it in inv.items
        ],
    }


@router.get("/invoices")
def list_invoices(
    invoice_type: Optional[str] = None,
    status: Optional[str] = None,
    q: str = Query(default=""),
    auth: AuthContext = Depends(require_permission("invoice.view")),
    db: Session = Depends(get_db),
):
    query = db.query(Invoice)
    if invoice_type:
        query = query.filter(Invoice.invoice_type == invoice_type.upper())
    if status:
        query = query.filter(Invoice.status == status.upper())
    if q.strip():
        like = f"%{q.strip()}%"
        query = query.filter(or_(Invoice.invoice_number.ilike(like), Invoice.verification_code.ilike(like)))
    return [_serialize_invoice(i) for i in query.order_by(Invoice.id.desc()).limit(200).all()]


@router.post("/invoices", status_code=201)
def issue_invoice(body: InvoiceCreateBody, auth: AuthContext = Depends(require_permission("invoice.create")), db: Session = Depends(get_db)):
    try:
        inv = create_invoice(db, body.model_dump(), auth.user, auth.device_uuid)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    record_audit(db, "INVOICE_ISSUED", "invoice", str(inv.id), {"invoice_number": inv.invoice_number, "total": inv.total_amount}, auth=auth)
    db.commit()
    db.refresh(inv)
    return _serialize_invoice(inv)


@router.get("/invoices/{invoice_id}")
def get_invoice(invoice_id: int, auth: AuthContext = Depends(require_permission("invoice.view")), db: Session = Depends(get_db)):
    inv = db.query(Invoice).filter(Invoice.id == invoice_id).first()
    if not inv:
        raise HTTPException(status_code=404, detail="فاکتور یافت نشد.")
    return _serialize_invoice(inv)


@router.post("/invoices/{invoice_id}/void")
def void_invoice_route(invoice_id: int, body: VoidInvoiceBody, auth: AuthContext = Depends(require_permission("invoice.void")), db: Session = Depends(get_db)):
    inv = db.query(Invoice).filter(Invoice.id == invoice_id).first()
    if not inv:
        raise HTTPException(status_code=404, detail="فاکتور یافت نشد.")
    try:
        inv = void_invoice(db, inv, body.reason, auth.user, auth.device_uuid)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    record_audit(db, "INVOICE_VOIDED", "invoice", str(inv.id), {"reason": body.reason}, auth=auth)
    db.commit()
    db.refresh(inv)
    return _serialize_invoice(inv)


@router.get("/invoices/{invoice_id}/pdf")
def download_invoice_pdf(invoice_id: int, auth: AuthContext = Depends(require_permission("invoice.view")), db: Session = Depends(get_db)):
    inv = db.query(Invoice).filter(Invoice.id == invoice_id).first()
    if not inv:
        raise HTTPException(status_code=404, detail="فاکتور یافت نشد.")
    store = db.query(StoreSetting).first()
    pdf_bytes = render_invoice_pdf(inv, store)
    return Response(
        content=pdf_bytes,
        media_type="application/pdf",
        headers={"Content-Disposition": f'inline; filename="{inv.invoice_number}.pdf"'},
    )


@router.get("/invoices/{invoice_id}/qr")
def download_invoice_qr(invoice_id: int, db: Session = Depends(get_db)):
    inv = db.query(Invoice).filter(Invoice.id == invoice_id).first()
    if not inv:
        raise HTTPException(status_code=404, detail="فاکتور یافت نشد.")
    png = generate_invoice_qr_png(inv.verification_code)
    return Response(content=png, media_type="image/png")


# ── Gold Weight Ledger & Live Calculator ──────────────────────────────────────
@router.post("/gold/calculate")
def calculate_gold_item_preview(body: GoldCalcReq, auth: AuthContext = Depends(require_permission("invoice.view")), db: Session = Depends(get_db)):
    store = db.query(StoreSetting).first()
    rate = int(body.gold_rate_18k or (store.gold_rate_18k if store else 5500000))
    tax_rate = float(body.tax_rate_percent if body.tax_rate_percent is not None else (store.tax_rate_percent if store else 9.0))
    vat_ojrat = bool(body.vat_on_ojrat_only if body.vat_on_ojrat_only is not None else (store.vat_on_ojrat_only if store else True))
    return calculate_jewelry_pricing(
        weight_gram=body.weight_gram,
        stone_weight_gram=body.stone_weight_gram,
        purity=body.purity,
        gold_rate_18k=rate,
        ojrat_type=body.ojrat_type,
        ojrat_value=body.ojrat_value,
        profit_percent=body.profit_percent,
        tax_rate_percent=tax_rate,
        apply_tax=body.apply_tax,
        vat_on_ojrat_only=vat_ojrat,
    )


@router.get("/gold/ledger")
def list_gold_ledger(auth: AuthContext = Depends(require_permission("accounting.view")), db: Session = Depends(get_db)):
    rows = db.query(GoldLedgerMovement).order_by(GoldLedgerMovement.id.desc()).limit(200).all()
    custs = {c.id: c.full_name for c in db.query(Customer).all()}
    vault_balance = round(sum(float(m.equivalent_18k_gram) for m in db.query(GoldLedgerMovement).all()), 3)
    return {
        "vault_18k_balance_gram": vault_balance,
        "movements": [
            {
                "id": m.id,
                "movement_type": m.movement_type,
                "gross_weight_gram": m.gross_weight_gram,
                "purity": m.purity,
                "equivalent_18k_gram": m.equivalent_18k_gram,
                "customer_id": m.customer_id,
                "customer_name": custs.get(m.customer_id, "") if m.customer_id else "",
                "jalali_date": m.jalali_date,
                "note": m.note,
            }
            for m in rows
        ],
    }


@router.post("/gold/ledger", status_code=201)
def create_gold_ledger_entry(body: GoldLedgerCreate, auth: AuthContext = Depends(require_permission("accounting.write")), db: Session = Depends(get_db)):
    mt = body.movement_type.upper()
    if mt not in ("IN", "OUT", "PURCHASE", "SETTLEMENT"):
        raise HTTPException(status_code=400, detail="نوع حرکت وزنی طلا نامعتبر است.")
    eq18 = to_18k_equivalent(body.gross_weight_gram, body.purity)
    signed_eq = eq18 if mt in ("IN", "PURCHASE") else -eq18

    if body.customer_id:
        cust = db.query(Customer).filter(Customer.id == body.customer_id).first()
        if not cust:
            raise HTTPException(status_code=404, detail="مشتری یافت نشد.")
        # Customer gives gold IN -> reduces customer's gold debt; OUT -> customer owes gold
        cust.gold_balance_gram = round(float(cust.gold_balance_gram) + (-eq18 if mt in ("IN", "SETTLEMENT") else eq18), 3)

    m = GoldLedgerMovement(
        movement_type=mt,
        gross_weight_gram=round(body.gross_weight_gram, 3),
        purity=body.purity,
        equivalent_18k_gram=round(signed_eq, 3),
        customer_id=body.customer_id,
        jalali_date=to_jalali_date(utcnow()),
        note=body.note,
        created_by=auth.user.id,
    )
    db.add(m)
    record_audit(db, "GOLD_LEDGER_ENTRY", "gold_ledger", "", {"mt": mt, "eq18": signed_eq}, auth=auth)
    db.commit()
    db.refresh(m)
    vault_balance = round(sum(float(x.equivalent_18k_gram) for x in db.query(GoldLedgerMovement).all()), 3)
    return {"id": m.id, "equivalent_18k_gram": m.equivalent_18k_gram, "vault_18k_balance_gram": vault_balance}


# PUBLIC Anti-Fraud Server-Side Verification Endpoint
@router.get("/verify/{verification_code}")
def public_verify_invoice(verification_code: str, db: Session = Depends(get_db)):
    return verify_invoice_authenticity(db, verification_code)
