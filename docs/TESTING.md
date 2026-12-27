# مستندات آزمون سیستم (Testing Documentation)

## مجموعه آزمون‌های خودکار Backend (`pytest`)
مسیر: `backend/tests/test_onyx_system.py`

| آزمون | پوشش | نتیجه |
|---|---|---|
| `test_health_and_about` | سلامت سرور، برندینگ ONYX و نام برنامه‌نویس (`Pezhman Aminpour`) | PASSED |
| `test_auth_rbac_and_device_revocation` | ورود JWT، محدودسازی نقش `SELLER` روی کاربران (`403`)، ابطال دستگاه گم‌شده و قطع فوری نشست (`401`) | PASSED |
| `test_excel_import_with_embedded_images_and_ambiguity_guard` | ساخت `.xlsx` واقعی با سرستون‌های فارسی و ۲ تصویر تعبیه‌شده، استخراج و اتصال دقیق به هر ردیف، ورود گروهی و جست‌وجوی بارکد | PASSED |
| `test_accounting_invoice_antifraud_pdf_and_void` | رد سند نامتوازن، صدور فاکتور با امضای `Ed25519`، جلوگیری از ثبت تکراری (`idempotency_key`)، کسر دقیق موجودی، ترازنامه متوازن، تولید PDF و QR PNG، استعلام معتبر، تشخیص دستکاری دیتابیس (`tampered=true`)، ابطال رسمی و بازگشت موجودی | PASSED |
| `test_sync_conflict_storefront_and_backup` | تشخیص تعارض نسخه (`CONFLICT`) در همگام‌سازی چنددستگاهی، کاتالوگ آنلاین، ثبت سفارش اینترنتی و تبدیل به فاکتور رسمی، پشتیبان‌گیری رمزنگاری‌شده و راستی‌آزمایی بازیابی (`SHA-256`) | PASSED |

## اجرای آزمون‌ها
```bash
cd backend
PYTHONPATH=. .venv/bin/pytest -v
```
