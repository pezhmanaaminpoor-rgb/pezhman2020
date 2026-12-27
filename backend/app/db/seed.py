from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.security import ROLE_DEFINITIONS, hash_password
from app.models.entities import Account, Brand, Category, Role, StoreSetting, User, Warehouse

# Standard Iranian Jewelry & Gold Shop Chart of Accounts (کدینگ استاندارد حسابداری)
CHART_OF_ACCOUNTS = [
    # کد کل (Level 1)
    ("100", "دارایی‌ها", "ASSET", None, 1, False, True),
    ("200", "بدهی‌ها", "LIABILITY", None, 1, False, True),
    ("300", "حقوق صاحبان سهام", "EQUITY", None, 1, False, True),
    ("400", "درآمدها و فروش", "REVENUE", None, 1, False, True),
    ("500", "بهای تمام‌شده و هزینه‌ها", "EXPENSE", None, 1, False, True),
    # کد معین (Level 2)
    ("101", "صندوق اصلی فروشگاه", "ASSET", "100", 2, True, True),
    ("102", "حساب بانکی اصلی", "ASSET", "100", 2, True, True),
    ("103", "حساب‌های دریافتنی (بدهکاران)", "ASSET", "100", 2, False, True),
    ("104", "موجودی کالا (طلا و جواهرات)", "ASSET", "100", 2, False, True),
    ("105", "اسناد دریافتنی (چک‌های نزد صندوق)", "ASSET", "100", 2, False, True),
    ("201", "حساب‌های پرداختنی (بستانکاران)", "LIABILITY", "200", 2, False, True),
    ("202", "اسناد پرداختنی (چک‌های صادره)", "LIABILITY", "200", 2, False, True),
    ("203", "مالیات بر ارزش افزوده پرداختنی", "LIABILITY", "200", 2, False, True),
    ("301", "سرمایه اولیه", "EQUITY", "300", 2, False, True),
    ("401", "درآمد فروش طلا و جواهرات", "REVENUE", "400", 2, False, True),
    ("402", "سایر درآمدها و اجرت", "REVENUE", "400", 2, False, True),
    ("403", "تخفیفات و برگشت از فروش", "REVENUE", "400", 2, False, True),
    ("501", "بهای تمام‌شده کالای فروش‌رفته و خرید", "EXPENSE", "500", 2, False, True),
    ("502", "هزینه‌های عملیاتی و جاری", "EXPENSE", "500", 2, False, True),
    ("503", "هزینه اجاره و شارژ فروشگاه", "EXPENSE", "500", 2, False, True),
    ("504", "هزینه حقوق و دستمزد", "EXPENSE", "500", 2, False, True),
]

DEFAULT_CATEGORIES = [
    ("انگشتر", "ring"),
    ("گردنبند", "necklace"),
    ("دستبند", "bracelet"),
    ("گوشواره", "earring"),
    ("سرویس طلا", "jewelry-set"),
    ("سکه و شمش", "coin-bullion"),
]


def seed_initial_data(db: Session) -> None:
    """Seeds essential structural master data only (roles, super admin, chart of accounts, store config).
    Does NOT inject fake invoices, dummy sales, or placeholder transactions."""
    # 1. Roles
    role_map = {}
    for rdef in ROLE_DEFINITIONS:
        existing = db.query(Role).filter(Role.code == rdef["code"]).first()
        if not existing:
            existing = Role(
                code=rdef["code"],
                title_fa=rdef["title_fa"],
                permissions=rdef["permissions"],
                is_system=True,
            )
            db.add(existing)
            db.flush()
        role_map[rdef["code"]] = existing

    # 2. Super Admin user
    if not db.query(User).filter(User.username == settings.DEFAULT_ADMIN_USERNAME).first():
        admin = User(
            username=settings.DEFAULT_ADMIN_USERNAME,
            full_name=settings.DEFAULT_ADMIN_FULLNAME,
            password_hash=hash_password(settings.DEFAULT_ADMIN_PASSWORD),
            role_id=role_map["SUPER_ADMIN"].id,
            is_active=True,
        )
        db.add(admin)

    # 3. Store settings
    if not db.query(StoreSetting).first():
        db.add(
            StoreSetting(
                store_name=settings.BRAND_NAME,
                subtitle=settings.BRAND_SUBTITLE,
                tax_rate_percent=9.0,
                currency_label="تومان",
                invoice_prefix="ONX",
                developer_credit=settings.DEVELOPER_CREDIT,
            )
        )

    # 4. Default main warehouse
    if not db.query(Warehouse).filter(Warehouse.code == "WH-MAIN").first():
        db.add(
            Warehouse(
                code="WH-MAIN",
                name="انبار مرکزی گالری ONYX",
                location="گالری اصلی",
                is_default=True,
                is_active=True,
            )
        )

    # 5. Default ONYX brand
    if not db.query(Brand).filter(Brand.name == "ONYX").first():
        db.add(Brand(name="ONYX", description="OMID GOLD & JEWELRY"))

    # 6. Core jewelry categories (empty until real products are added or imported)
    for cat_name, cat_slug in DEFAULT_CATEGORIES:
        if not db.query(Category).filter(Category.slug == cat_slug).first():
            db.add(Category(name=cat_name, slug=cat_slug, is_visible=True))

    # 7. Standard double-entry Chart of Accounts
    acc_map = {}
    for code, name, acc_type, parent_code, level, is_cash_bank, is_system in CHART_OF_ACCOUNTS:
        existing = db.query(Account).filter(Account.code == code).first()
        if not existing:
            parent_id = acc_map[parent_code].id if parent_code and parent_code in acc_map else None
            existing = Account(
                code=code,
                name=name,
                account_type=acc_type,
                parent_id=parent_id,
                level=level,
                is_cash_bank=is_cash_bank,
                is_system=is_system,
                balance=0,
            )
            db.add(existing)
            db.flush()
        acc_map[code] = existing

    db.commit()
