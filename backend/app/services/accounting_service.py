from typing import Dict, List, Optional

from sqlalchemy.orm import Session

from app.core.jalali import to_jalali_date, utcnow
from app.models.entities import Account, Customer, JournalEntry, JournalLine


def _next_entry_no(db: Session) -> str:
    last = db.query(JournalEntry).order_by(JournalEntry.id.desc()).first()
    seq = (last.id + 1) if last else 1
    return f"JRN-{seq:06d}"


def get_account_by_code(db: Session, code: str) -> Account:
    acc = db.query(Account).filter(Account.code == code).first()
    if not acc:
        raise ValueError(f"حساب با کد {code} در کدینگ حسابداری یافت نشد.")
    return acc


def apply_account_delta(account: Account, debit: int, credit: int) -> None:
    """Normal balance rules: ASSET/EXPENSE debit+, LIABILITY/EQUITY/REVENUE credit+."""
    if account.account_type in ("ASSET", "EXPENSE"):
        account.balance += int(debit) - int(credit)
    else:
        account.balance += int(credit) - int(debit)


def post_journal_entry(
    db: Session,
    description: str,
    lines: List[Dict],
    source_type: str = "MANUAL",
    source_id: Optional[int] = None,
    created_by: Optional[int] = None,
    jalali_date: Optional[str] = None,
) -> JournalEntry:
    """Posts a strictly balanced double-entry journal entry.
    Each line dict: {account_id, debit, credit, customer_id?, description?}."""
    if not lines or len(lines) < 2:
        raise ValueError("سند حسابداری باید حداقل شامل دو آرتیکل (بدهکار و بستانکار) باشد.")

    total_debit = 0
    total_credit = 0
    for ln in lines:
        d = int(ln.get("debit", 0) or 0)
        c = int(ln.get("credit", 0) or 0)
        if d < 0 or c < 0:
            raise ValueError("مبالغ بدهکار و بستانکار نمی‌توانند منفی باشند.")
        if d == 0 and c == 0:
            raise ValueError("هر آرتیکل باید دارای مبلغ بدهکار یا بستانکار غیرصفر باشد.")
        total_debit += d
        total_credit += c

    if total_debit != total_credit:
        raise ValueError(
            f"سند حسابداری تراز نیست! جمع بدهکار ({total_debit:,}) با جمع بستانکار ({total_credit:,}) برابر نیست."
        )

    now = utcnow()
    entry = JournalEntry(
        entry_no=_next_entry_no(db),
        entry_date=now,
        jalali_date=jalali_date or to_jalali_date(now),
        description=description,
        source_type=source_type,
        source_id=source_id,
        total_debit=total_debit,
        total_credit=total_credit,
        status="POSTED",
        created_by=created_by,
    )
    db.add(entry)
    db.flush()

    for ln in lines:
        account = db.query(Account).filter(Account.id == int(ln["account_id"])).first()
        if not account:
            raise ValueError(f"حساب با شناسه {ln['account_id']} یافت نشد.")
        d = int(ln.get("debit", 0) or 0)
        c = int(ln.get("credit", 0) or 0)
        cust_id = ln.get("customer_id")
        jline = JournalLine(
            entry_id=entry.id,
            account_id=account.id,
            customer_id=cust_id,
            debit=d,
            credit=c,
            description=ln.get("description", ""),
        )
        db.add(jline)
        apply_account_delta(account, d, c)

        # Synchronize customer ledger balance when line hits AR (103) or AP (201)
        if cust_id:
            cust = db.query(Customer).filter(Customer.id == cust_id).first()
            if cust and account.code in ("103", "201"):
                cust.balance += d - c

    db.flush()
    return entry


def compute_profit_and_loss(db: Session) -> Dict:
    accounts = db.query(Account).filter(Account.level >= 2).all()
    revenues = []
    expenses = []
    total_revenue = 0
    total_expense = 0
    for a in accounts:
        if a.account_type == "REVENUE":
            amt = int(a.balance)
            if a.code == "403":  # Sales discounts / returns contra-revenue
                amt = -abs(amt) if amt < 0 else -amt
            revenues.append({"id": a.id, "code": a.code, "name": a.name, "amount": amt})
            total_revenue += amt
        elif a.account_type == "EXPENSE":
            amt = int(a.balance)
            expenses.append({"id": a.id, "code": a.code, "name": a.name, "amount": amt})
            total_expense += amt
    return {
        "revenues": revenues,
        "expenses": expenses,
        "total_revenue": total_revenue,
        "total_expense": total_expense,
        "net_profit": total_revenue - total_expense,
    }


def compute_balance_sheet(db: Session) -> Dict:
    accounts = db.query(Account).filter(Account.level >= 2).all()
    assets, liabilities, equity = [], [], []
    total_assets = total_liabilities = total_equity = 0
    for a in accounts:
        row = {"id": a.id, "code": a.code, "name": a.name, "balance": int(a.balance)}
        if a.account_type == "ASSET":
            assets.append(row)
            total_assets += int(a.balance)
        elif a.account_type == "LIABILITY":
            liabilities.append(row)
            total_liabilities += int(a.balance)
        elif a.account_type == "EQUITY":
            equity.append(row)
            total_equity += int(a.balance)
    pnl = compute_profit_and_loss(db)
    retained = pnl["net_profit"]
    return {
        "assets": assets,
        "liabilities": liabilities,
        "equity": equity,
        "current_period_net_profit": retained,
        "total_assets": total_assets,
        "total_liabilities": total_liabilities,
        "total_equity_including_profit": total_equity + retained,
        "balanced": total_assets == (total_liabilities + total_equity + retained),
    }
