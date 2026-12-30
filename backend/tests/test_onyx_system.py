import io
import os
import tempfile
from pathlib import Path

import openpyxl
import pytest
from fastapi.testclient import TestClient
from openpyxl.drawing.image import Image as XLImage
from PIL import Image

# Configure isolated test DB before importing app
_TMPDIR = tempfile.mkdtemp(prefix="onyx_test_")
os.environ["DATABASE_URL"] = f"sqlite:///{Path(_TMPDIR) / 'test_onyx.db'}"
os.environ["DEFAULT_ADMIN_PASSWORD"] = "Onyx@TestAdmin2026!"

from app.core.config import settings
from app.db.database import SessionLocal
from app.main import app
from app.models.entities import Invoice

settings.UPLOAD_DIR = Path(_TMPDIR) / "uploads"
settings.BACKUP_DIR = Path(_TMPDIR) / "backups"
settings.KEYS_DIR = Path(_TMPDIR) / "keys"
for _d in (settings.UPLOAD_DIR, settings.BACKUP_DIR, settings.KEYS_DIR):
    _d.mkdir(parents=True, exist_ok=True)


@pytest.fixture(scope="module")
def client():
    with TestClient(app) as c:
        yield c


def _login(client: TestClient, username: str, password: str, device_uuid: str = "dev-test-1"):
    r = client.post(
        "/api/v1/auth/login",
        json={
            "username": username,
            "password": password,
            "device_uuid": device_uuid,
            "device_name": "Test Device",
            "platform": "android",
        },
    )
    assert r.status_code == 200, r.text
    return r.json()


def test_health_and_about(client: TestClient):
    r = client.get("/health")
    assert r.status_code == 200
    assert "ONYX" in r.json()["brand"]
    about = client.get("/api/v1/about")
    assert about.status_code == 200
    assert about.json()["developer"] == "Pezhman Aminpour"


def test_auth_rbac_and_device_revocation(client: TestClient):
    admin_data = _login(client, "admin", "Onyx@TestAdmin2026!", "dev-admin-1")
    admin_hdr = {"Authorization": f"Bearer {admin_data['access_token']}"}

    # Create a Seller user
    ru = client.post(
        "/api/v1/users",
        headers=admin_hdr,
        json={
            "username": "seller1",
            "full_name": "فروشنده اول",
            "password": "SellerPassword123!",
            "role_code": "SELLER",
        },
    )
    assert ru.status_code == 201, ru.text

    seller_data = _login(client, "seller1", "SellerPassword123!", "dev-seller-lost")
    seller_hdr = {"Authorization": f"Bearer {seller_data['access_token']}"}

    # Seller cannot manage users (403)
    assert client.get("/api/v1/users", headers=seller_hdr).status_code == 403

    # Revoke lost device -> seller session immediately blocked
    devs = client.get("/api/v1/devices", headers=admin_hdr).json()
    lost_dev = next(d for d in devs if d["device_uuid"] == "dev-seller-lost")
    assert client.patch(f"/api/v1/devices/{lost_dev['id']}", headers=admin_hdr, json={"is_revoked": True}).status_code == 200
    assert client.get("/api/v1/auth/me", headers=seller_hdr).status_code == 401


def test_excel_import_with_embedded_images_and_ambiguity_guard(client: TestClient):
    admin_hdr = {"Authorization": f"Bearer {_login(client, 'admin', 'Onyx@TestAdmin2026!')['access_token']}"}

    # Build real XLSX with Persian columns + 2 distinct anchored product images
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["نام محصول", "کد محصول", "بارکد", "دسته‌بندی", "عیار", "وزن (گرم)", "قیمت خرید", "قیمت فروش", "تعداد موجودی", "تصویر"])
    ws.append(["انگشتر طلا اونیکس مدل رویال", "RNG-1001", "6260000000011", "انگشتر", "18K", 4.5, 22000000, 26500000, 5, ""])
    ws.append(["گردنبند طلا اونیکس مدل سولیتیر", "NCK-2002", "6260000000028", "گردنبند", "18K", 8.2, 41000000, 48000000, 3, ""])

    img1_path = Path(_TMPDIR) / "ring.png"
    img2_path = Path(_TMPDIR) / "neck.png"
    Image.new("RGB", (60, 60), color=(212, 175, 82)).save(img1_path)
    Image.new("RGB", (60, 60), color=(30, 30, 30)).save(img2_path)

    xl_img1 = XLImage(str(img1_path))
    xl_img1.anchor = "J2"
    ws.add_image(xl_img1)

    xl_img2 = XLImage(str(img2_path))
    xl_img2.anchor = "J3"
    ws.add_image(xl_img2)

    buf = io.BytesIO()
    wb.save(buf)
    buf.seek(0)

    r_up = client.post(
        "/api/v1/excel/upload",
        headers=admin_hdr,
        files={"file": ("jewelry_stock.xlsx", buf.getvalue(), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")},
    )
    assert r_up.status_code == 200, r_up.text
    preview = r_up.json()
    assert preview["summary"]["total_rows"] == 2
    assert preview["summary"]["images_matched"] == 2
    assert preview["rows"][0]["image_match_status"] == "MATCHED"
    assert preview["rows"][1]["image_match_status"] == "MATCHED"
    assert preview["rows"][0]["image_url"] != preview["rows"][1]["image_url"]

    # Commit Excel import
    r_commit = client.post(f"/api/v1/excel/jobs/{preview['job_id']}/commit", headers=admin_hdr, json={})
    assert r_commit.status_code == 200, r_commit.text
    assert r_commit.json()["created"] == 2
    assert r_commit.json()["images_linked"] == 2

    # Barcode lookup works immediately
    r_bc = client.get("/api/v1/products/barcode/6260000000011", headers=admin_hdr)
    assert r_bc.status_code == 200
    assert r_bc.json()["sku"] == "RNG-1001"
    assert r_bc.json()["image_url"] is not None


def test_accounting_invoice_antifraud_pdf_and_void(client: TestClient):
    admin_hdr = {"Authorization": f"Bearer {_login(client, 'admin', 'Onyx@TestAdmin2026!')['access_token']}"}

    # Unbalanced journal entry must be rejected
    accs = client.get("/api/v1/accounting/accounts", headers=admin_hdr).json()
    cash_id = next(a["id"] for a in accs if a["code"] == "101")
    rev_id = next(a["id"] for a in accs if a["code"] == "401")
    bad_je = client.post(
        "/api/v1/accounting/journal",
        headers=admin_hdr,
        json={"description": "سند نامتوازن", "lines": [{"account_id": cash_id, "debit": 100000}, {"account_id": rev_id, "credit": 90000}]},
    )
    assert bad_je.status_code == 400

    # Create customer
    cust = client.post("/api/v1/customers", headers=admin_hdr, json={"full_name": "سارا رضایی", "mobile": "09121112233"}).json()
    prod = client.get("/api/v1/products/barcode/6260000000011", headers=admin_hdr).json()
    initial_stock = prod["total_stock"]

    # Issue official signed SALE invoice with partial credit (10M remaining)
    inv_res = client.post(
        "/api/v1/invoices",
        headers=admin_hdr,
        json={
            "invoice_type": "SALE",
            "customer_id": cust["id"],
            "paid_amount": 16500000,
            "idempotency_key": "idem-sale-001",
            "items": [{"product_id": prod["id"], "quantity": 1, "unit_price": 26500000}],
        },
    )
    assert inv_res.status_code == 201, inv_res.text
    inv = inv_res.json()
    assert inv["total_amount"] == 26500000
    assert inv["remaining_amount"] == 10000000

    # Idempotency: replaying same key returns same invoice without double-deducting stock
    inv_dup = client.post(
        "/api/v1/invoices",
        headers=admin_hdr,
        json={
            "invoice_type": "SALE",
            "customer_id": cust["id"],
            "paid_amount": 16500000,
            "idempotency_key": "idem-sale-001",
            "items": [{"product_id": prod["id"], "quantity": 1, "unit_price": 26500000}],
        },
    ).json()
    assert inv_dup["id"] == inv["id"]

    # Stock deducted once
    after_stock = client.get("/api/v1/products/barcode/6260000000011", headers=admin_hdr).json()["total_stock"]
    assert after_stock == initial_stock - 1

    # Balance sheet strictly balanced!
    bs = client.get("/api/v1/reports/balance-sheet", headers=admin_hdr).json()
    assert bs["balanced"] is True

    # PDF & QR PNG endpoints work
    pdf_r = client.get(f"/api/v1/invoices/{inv['id']}/pdf", headers=admin_hdr)
    assert pdf_r.status_code == 200 and pdf_r.content.startswith(b"%PDF")
    qr_r = client.get(f"/api/v1/invoices/{inv['id']}/qr")
    assert qr_r.status_code == 200 and qr_r.content.startswith(b"\x89PNG")

    # Public server-side verification -> authentic=True
    ver_ok = client.get(f"/api/v1/verify/{inv['verification_code']}").json()
    assert ver_ok["found"] is True
    assert ver_ok["authentic"] is True
    assert ver_ok["tampered"] is False

    # Simulate database tampering -> MUST detect tampering!
    db = SessionLocal()
    db_inv = db.query(Invoice).filter(Invoice.id == inv["id"]).first()
    db_inv.total_amount = 1000
    db.commit()
    ver_tampered = client.get(f"/api/v1/verify/{inv['verification_code']}").json()
    assert ver_tampered["authentic"] is False
    assert ver_tampered["tampered"] is True
    # Restore amount before void test
    db_inv.total_amount = 26500000
    db.commit()
    db.close()

    # Void invoice officially -> restores stock
    void_r = client.post(f"/api/v1/invoices/{inv['id']}/void", headers=admin_hdr, json={"reason": "انصراف مشتری با تأیید مدیر"})
    assert void_r.status_code == 200
    assert void_r.json()["status"] == "VOIDED"
    restored_stock = client.get("/api/v1/products/barcode/6260000000011", headers=admin_hdr).json()["total_stock"]
    assert restored_stock == initial_stock


def test_sync_conflict_storefront_and_backup(client: TestClient):
    admin_hdr = {"Authorization": f"Bearer {_login(client, 'admin', 'Onyx@TestAdmin2026!')['access_token']}"}
    prod = client.get("/api/v1/products/barcode/6260000000028", headers=admin_hdr).json()

    # Multi-device sync conflict detection (stale client_version)
    r_push = client.post(
        "/api/v1/sync/push",
        headers=admin_hdr,
        json={
            "device_uuid": "dev-tablet-2",
            "mutations": [
                {
                    "idempotency_key": "mut-stale-001",
                    "entity_type": "product",
                    "entity_id": prod["id"],
                    "client_version": 0,
                    "payload": {"sale_price": 999999},
                }
            ],
        },
    )
    assert r_push.status_code == 200
    assert r_push.json()["results"][0]["status"] == "CONFLICT"

    # Storefront catalog & order placement -> convert to invoice
    cat = client.get("/api/v1/storefront/products").json()
    assert len(cat) >= 2
    ord_r = client.post(
        "/api/v1/storefront/orders",
        json={
            "customer_name": "امیر محمدی",
            "customer_phone": "09123334455",
            "items": [{"product_id": prod["id"], "quantity": 1}],
        },
    )
    assert ord_r.status_code == 201
    conv = client.post(f"/api/v1/orders/{ord_r.json()['id']}/convert-invoice", headers=admin_hdr)
    assert conv.status_code == 200
    assert "ONX-SL-" in conv.json()["invoice_number"]

    # Encrypted Backup & SHA-256 restore integrity check
    bkp = client.post("/api/v1/backups", headers=admin_hdr)
    assert bkp.status_code == 201
    bkp_id = bkp.json()["id"]
    ver = client.post(f"/api/v1/backups/{bkp_id}/restore-verify", headers=admin_hdr)
    assert ver.status_code == 200
    assert ver.json()["verified"] is True
    assert ver.json()["table_row_counts"]["invoices"] >= 2


def test_goldsmith_pricing_tradein_ledger_and_migration(client: TestClient):
    import sqlite3
    from sqlalchemy import create_engine
    from app.db.migrations import ensure_schema_migrations

    admin_hdr = {"Authorization": f"Bearer {_login(client, 'admin', 'Onyx@TestAdmin2026!')['access_token']}"}

    # 1. Update live gold 18K rate -> Mazaneh auto-computed
    r_rate = client.patch("/api/v1/gold/rates", headers=admin_hdr, json={"gold_rate_18k": 6000000})
    assert r_rate.status_code == 200
    assert r_rate.json()["gold_rate_18k"] == 6000000
    assert r_rate.json()["mazaneh_rate"] == round(6000000 * 4.3318)

    # 2. Create live-gold jewelry product (10g, 1g stone -> 9g net 18K, 10% ojrat, 7% profit)
    p_res = client.post(
        "/api/v1/products",
        headers=admin_hdr,
        json={
            "sku": "GLD-BR-900",
            "name": "دستبند کارتیه اونیکس",
            "purity": "18K",
            "weight_gram": 10.0,
            "stone_weight_gram": 1.0,
            "ojrat_type": "PERCENT",
            "ojrat_value": 10.0,
            "profit_percent": 7.0,
            "use_live_gold_price": True,
            "initial_stock": 2,
        },
    )
    assert p_res.status_code == 201, p_res.text
    prod = p_res.json()
    # Gold base = 9 * 6,000,000 = 54,000,000; Ojrat 10% = 5,400,000; Profit 7% of 59,400,000 = 4,158,000 -> 63,558,000
    assert prod["sale_price"] == 63558000

    # 3. Issue goldsmith invoice with VAT on ojrat+profit + 2g used gold trade-in @ 5,800,000 + split cash/card
    inv_res = client.post(
        "/api/v1/invoices",
        headers=admin_hdr,
        json={
            "invoice_type": "SALE",
            "customer_name": "مهسا کریمی",
            "apply_tax": True,
            "vat_on_ojrat_only": True,
            "tax_rate_percent": 9.0,
            "trade_in_weight_gram": 2.0,
            "trade_in_purity": "18K",
            "trade_in_price_per_gram": 5800000,
            "cash_paid": 30000000,
            "card_paid": 22818220,
            "payment_method": "MIXED",
            "items": [
                {
                    "product_id": prod["id"],
                    "quantity": 1,
                    "use_gold_formula": True,
                }
            ],
        },
    )
    assert inv_res.status_code == 201, inv_res.text
    inv = inv_res.json()
    # VAT 9% of (5,400,000 + 4,158,000 = 9,558,000) = 860,220
    # Gross = 63,558,000 + 860,220 = 64,418,220; Trade-in = 11,600,000 -> Total = 52,818,220
    assert inv["tax_amount"] == 860220
    assert inv["trade_in_amount"] == 11600000
    assert inv["total_amount"] == 52818220
    assert inv["remaining_amount"] == 0

    # Balance sheet remains strictly balanced after mixed cash+card+trade-in+VAT
    bs = client.get("/api/v1/reports/balance-sheet", headers=admin_hdr).json()
    assert bs["balanced"] is True

    # 4. Gold weight ledger reflects -9g sale and +2g trade-in, plus manual 24K inflow
    ledger_before = client.get("/api/v1/gold/ledger", headers=admin_hdr).json()
    assert len(ledger_before["movements"]) >= 2
    add_gold = client.post(
        "/api/v1/gold/ledger",
        headers=admin_hdr,
        json={"movement_type": "IN", "gross_weight_gram": 10.0, "purity": "24K", "note": "شمش گاوصندوق"},
    )
    assert add_gold.status_code == 201
    assert add_gold.json()["equivalent_18k_gram"] > 13.0

    # 5. Verify legacy DB column migration helper adds missing columns cleanly
    legacy_db = Path(_TMPDIR) / "legacy.db"
    con = sqlite3.connect(str(legacy_db))
    con.execute("CREATE TABLE store_settings (id INTEGER PRIMARY KEY, store_name VARCHAR(50))")
    con.execute("CREATE TABLE products (id INTEGER PRIMARY KEY, sku VARCHAR(50))")
    con.commit()
    con.close()
    leg_eng = create_engine(f"sqlite:///{legacy_db}")
    ensure_schema_migrations(leg_eng)
    con2 = sqlite3.connect(str(legacy_db))
    cols_s = {r[1] for r in con2.execute("PRAGMA table_info(store_settings)").fetchall()}
    cols_p = {r[1] for r in con2.execute("PRAGMA table_info(products)").fetchall()}
    con2.close()
    assert "gold_rate_18k" in cols_s and "ojrat_type" in cols_p

