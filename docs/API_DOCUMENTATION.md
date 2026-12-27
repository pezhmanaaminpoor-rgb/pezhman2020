# ONYX API Documentation (v1)

Base URL: `/api/v1` · Interactive OpenAPI/Swagger UI: `/docs`

## Auth, Users, Devices & Audit
- `GET /about` — Software info, Ed25519 key fingerprint, developer credit (`Pezhman Aminpour`).
- `POST /auth/login` — Authenticate and register/update device UUID; returns `access_token` + `refresh_token`.
- `POST /auth/refresh` — Exchange refresh token for new access token.
- `POST /auth/logout` — Revoke current session.
- `GET /auth/me` — Current user profile & effective permissions.
- `GET /roles` — List 6 system RBAC roles (`SUPER_ADMIN`, `STORE_MANAGER`, `ACCOUNTANT`, `SELLER`, `WAREHOUSE_KEEPER`, `OPERATOR`).
- `GET/POST/PATCH /users` — User management.
- `GET/PATCH /devices` — View connected devices; `is_revoked=true` immediately revokes all sessions on that device.
- `GET/PATCH /settings` — Store branding, tax rate, invoice prefix.
- `GET /audit-logs` — Security and financial audit trail.

## Inventory, Products & Smart Excel Import
- `GET/POST /categories`, `GET/POST /brands`, `GET/POST /warehouses`
- `GET/POST/PATCH /products` — Product CRUD with storefront sync flag.
- `GET /products/barcode/{code}` — Fast barcode/SKU lookup.
- `POST /products/{id}/image` — Upload product image.
- `GET/POST /inventory/movements` — Stock `IN`, `OUT`, `RETURN`, `TRANSFER`, `ADJUST`.
- `GET /excel/template` — Download RTL Persian `.xlsx` import template.
- `POST /excel/upload` — Analyze `.xlsx`/`.xls`, extract embedded/anchored images, return staged preview.
- `GET /excel/jobs` — Import history.
- `POST /excel/jobs/{id}/commit` — Transactional bulk commit after manager review.

## Dashboard, Double-Entry Accounting & Invoices
- `GET /dashboard/summary` — Real-time sales (daily/weekly/monthly), P&L, stock, debtors/creditors, 7-day chart, top products, device status, audit activity.
- `GET/POST /customers` & `GET /customers/{id}/statement` — CRM & customer ledger.
- `GET/POST /accounting/accounts` — Chart of Accounts (کدینگ کل/معین/تفصیلی).
- `GET/POST /accounting/journal` — Balanced double-entry journal postings.
- `GET/POST /accounting/payments` — Receipts, payments, expenses, income.
- `GET/POST/PATCH /accounting/checks` — Received/issued checks & clearing.
- `GET /reports/profit-loss`, `GET /reports/balance-sheet`
- `GET /reports/export/excel?report=sales|inventory|debtors`
- `GET/POST /invoices` — Smart invoices (`SALE`, `PROFORMA`, `PURCHASE`, `RETURN`) with `idempotency_key`.
- `POST /invoices/{id}/void` — Official void with mandatory reason & stock reversal.
- `GET /invoices/{id}/pdf` — Luxury ONYX RTL Persian PDF invoice.
- `GET /invoices/{id}/qr` — Verification QR code PNG.
- `GET /verify/{verification_code}` — **Public** server-side anti-fraud authenticity check.

## Online Storefront, Multi-Device Sync & Backups
- `GET /storefront/products`, `GET /storefront/products/{id}`, `GET /storefront/categories`
- `POST /storefront/orders` — Public online order submission.
- `GET /orders`, `PATCH /orders/{id}/status`, `POST /orders/{id}/convert-invoice`
- `GET /sync/pull?since_seq=N` — Delta sync pull.
- `POST /sync/push` — Idempotent offline batch push with optimistic version conflict detection.
- `WS /ws?device_uuid=...` — Live real-time WebSocket event stream.
- `GET/POST /backups`, `GET /backups/{id}/download`, `POST /backups/{id}/restore-verify`
