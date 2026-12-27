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
