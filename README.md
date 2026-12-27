# ONYX — OMID GOLD & JEWELRY
## Enterprise Accounting, Inventory, Anti-Fraud Invoicing, Online Storefront & Multi-Device System

**Architect & Developer:** Pezhman Aminpour  
**Version:** 1.0.0  
**Language / Calendar / Currency:** Persian (RTL) · Jalali (شمسی) · Iranian Toman (تومان)

---

## اجزای پروژه (Project Modules)

1. **`backend/`** — Python FastAPI + SQLAlchemy 2.0 (PostgreSQL 16 in production / SQLite WAL local) + WebSocket real-time sync + Ed25519 digital invoice signatures + SHA-256 tamper detection + QR code generation + Smart Excel importer (`.xlsx`/`.xls` with anchored & embedded image extraction) + Luxury black & gold RTL Persian PDF invoices + Fernet encrypted backup & restore + Full 6-role RBAC + Audit Log.
2. **`web/`** — React 18 + TypeScript + Vite 6 + Luxury Obsidian Black & Gold Vanilla CSS RTL Persian web app unifying:
   - **ویترین آنلاین (`/`)** — Live catalog, category/offer filters, search, product gallery modal, cart, online order submission.
   - **سامانه استعلام اصالت فاکتور (`/verify` & `/verify/:code`)** — Real server-side Ed25519 + SHA-256 verification portal.
   - **پنل مدیریت و حسابداری (`/admin`)** — Full real API-connected dashboard, double-entry accounting, checks, reports/Excel export, inventory, Excel image import wizard, smart anti-fraud invoicing + PDF/QR/void, CRM customers, online orders conversion, users/RBAC/device revocation, encrypted backups & About (`Pezhman Aminpour`).
3. **`android/`** — Native Android Kotlin + Jetpack Compose + Material Design 3 + Room offline cache & idempotent sync queue + Retrofit/OkHttp/WebSocket + CameraX + ML Kit 1D/2D Barcode Scanner (QR, Data Matrix, PDF417, Aztec, EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39) + EncryptedSharedPreferences + Luxury Black & Gold RTL Persian UI.
4. **`docs/`** — Architecture, PostgreSQL DDL Schema (`DATABASE_SCHEMA.sql`), API reference, Installation Guide, Backup & Restore Guide, and Testing Report.
5. **`docker-compose.yml`** — Production stack: PostgreSQL 16 + Redis 7 + FastAPI Backend + Nginx Web.

---

## شروع سریع (Quick Start)

### با Docker (محیط عملیاتی)
```bash
docker compose up --build -d
```
- ویترین آنلاین و پنل مدیریت: `http://localhost:8080`
- استعلام فاکتور: `http://localhost:8080/verify`
- مستندات تعاملی Swagger API: `http://localhost:8000/docs`

### اجرای محلی Backend و تست‌ها
```bash
cd backend
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
PYTHONPATH=. pytest -v
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

### اجرای محلی Web
```bash
cd web
npm install
npm run dev
```

### تعویض لوگو (Logo Replacement)
در حال حاضر یک لوگوی لوکس ONYX اختصاصی ساخته شده و در مسیرهای زیر قرار دارد. در صورت نیاز به جایگزینی با فایل لوگوی اصلی فروشگاه، کافی است همان فایل‌ها را جایگزین کنید:
- `backend/app/assets/onyx_logo.jpg` و `onyx_emblem.png`
- `web/public/assets/onyx_logo.jpg` و `onyx_emblem.png`
- `android/app/src/main/res/drawable/onyx_logo.jpg` و `onyx_emblem.png`

---

*Designed & Developed by Pezhman Aminpour*
