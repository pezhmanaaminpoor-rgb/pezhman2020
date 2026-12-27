# راهنمای نصب و راه‌اندازی (Installation & Deployment Guide)

## پیش‌نیازها
- Docker و Docker Compose (پیشنهادی برای محیط عملیاتی)
- یا برای توسعه محلی: Python 3.12+، Node.js 22+، JDK 17/21 و Android SDK 35

## ۱. راه‌اندازی کامل با Docker
1. فایل `.env` را در ریشه پروژه بسازید و مقادیر امن را تنظیم کنید:
   ```env
   POSTGRES_DB=onyx_db
   POSTGRES_USER=onyx_admin
   POSTGRES_PASSWORD=YOUR_STRONG_DB_PASSWORD
   SECRET_KEY=YOUR_64_CHAR_RANDOM_JWT_SECRET
   BACKUP_ENCRYPTION_KEY=YOUR_BASE64_FERNET_KEY
   DEFAULT_ADMIN_USERNAME=admin
   DEFAULT_ADMIN_PASSWORD=YOUR_STRONG_ADMIN_PASSWORD
   PUBLIC_BASE_URL=https://onyx.yourdomain.com
   ```
2. سرویس‌ها را اجرا کنید:
   ```bash
   docker compose up --build -d
   ```
3. بررسی سلامت سرویس:
   - `GET http://localhost:8000/health`
   - وب‌سایت و پنل مدیریت: `http://localhost:8080`
   - صفحه استعلام اصالت: `http://localhost:8080/verify`

> **نکته امنیتی:** در محیط عملیاتی حتماً Nginx را پشت HTTPS / TLS (مثلاً Let's Encrypt) قرار دهید و رمز عبور پیش‌فرض مدیر کل را پس از اولین ورود تغییر دهید.

## ۲. نصب نسخه Android
1. پروژه `android/` را با Android Studio باز کنید یا از خط فرمان بسازید:
   ```bash
   cd android
   gradle assembleDebug
   ```
2. فایل APK خروجی در مسیر `android/app/build/outputs/apk/debug/app-debug.apk` تولید می‌شود.
3. در صفحه ورود اپلیکیشن، آدرس سرور مرکزی (مثلاً `https://onyx.yourdomain.com` یا برای شبیه‌ساز `http://10.0.2.2:8000`) را وارد کنید.
