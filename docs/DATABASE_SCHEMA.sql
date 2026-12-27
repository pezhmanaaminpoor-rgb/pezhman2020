-- =============================================================================
-- ONYX Enterprise Accounting & Jewelry Management System
-- Client: ONYX - OMID GOLD & JEWELRY
-- Architect & Developer: Pezhman Aminpour
-- Version: 1.0.0
-- Target RDBMS: PostgreSQL 16 (compatible structure mirrored in SQLAlchemy ORM)
-- Currency: Iranian Toman (integer/numeric(18,0) to prevent float rounding)
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- 1. Roles & Permissions (RBAC)
CREATE TABLE IF NOT EXISTS roles (
    id              SERIAL PRIMARY KEY,
    code            VARCHAR(40) UNIQUE NOT NULL,
    title_fa        VARCHAR(100) NOT NULL,
    permissions     JSONB NOT NULL DEFAULT '[]'::jsonb,
    is_system       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Users
CREATE TABLE IF NOT EXISTS users (
    id              SERIAL PRIMARY KEY,
    username        VARCHAR(64) UNIQUE NOT NULL,
    full_name       VARCHAR(150) NOT NULL,
    phone           VARCHAR(32),
    email           VARCHAR(150),
    password_hash   VARCHAR(255) NOT NULL,
    role_id         INTEGER NOT NULL REFERENCES roles(id),
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 3. Connected Devices & Active Sessions
CREATE TABLE IF NOT EXISTS devices (
    id              SERIAL PRIMARY KEY,
    device_uuid     VARCHAR(100) UNIQUE NOT NULL,
    device_name     VARCHAR(150) NOT NULL,
    platform        VARCHAR(40) NOT NULL, -- android, web, desktop_pos
    app_version     VARCHAR(32),
    user_id         INTEGER REFERENCES users(id),
    is_authorized   BOOLEAN NOT NULL DEFAULT TRUE,
    is_revoked      BOOLEAN NOT NULL DEFAULT FALSE,
    permissions     JSONB NOT NULL DEFAULT '[]'::jsonb,
    last_seen_at    TIMESTAMPTZ,
    last_sync_seq   BIGINT NOT NULL DEFAULT 0,
    registered_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS user_sessions (
    id                  SERIAL PRIMARY KEY,
    user_id             INTEGER NOT NULL REFERENCES users(id),
    device_id           INTEGER REFERENCES devices(id),
    refresh_token_hash  VARCHAR(128) UNIQUE NOT NULL,
    ip_address          VARCHAR(64),
    user_agent          VARCHAR(255),
    is_revoked          BOOLEAN NOT NULL DEFAULT FALSE,
    expires_at          TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 4. Store Settings & Branding
CREATE TABLE IF NOT EXISTS store_settings (
    id                  SERIAL PRIMARY KEY,
    store_name          VARCHAR(150) NOT NULL DEFAULT 'ONYX',
    subtitle            VARCHAR(150) NOT NULL DEFAULT 'OMID GOLD & JEWELRY',
    phone               VARCHAR(50) DEFAULT '',
    address             TEXT DEFAULT '',
    economic_code       VARCHAR(64) DEFAULT '',
    national_id         VARCHAR(64) DEFAULT '',
    postal_code         VARCHAR(32) DEFAULT '',
    tax_rate_percent    NUMERIC(5,2) NOT NULL DEFAULT 9.00,
    currency_label      VARCHAR(32) NOT NULL DEFAULT 'تومان',
    invoice_prefix      VARCHAR(16) NOT NULL DEFAULT 'ONX',
    developer_credit    VARCHAR(150) NOT NULL DEFAULT 'Designed & Developed by Pezhman Aminpour',
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 5. Categories, Brands, Warehouses
CREATE TABLE IF NOT EXISTS categories (
    id          SERIAL PRIMARY KEY,
    name        VARCHAR(120) UNIQUE NOT NULL,
    slug        VARCHAR(120) UNIQUE NOT NULL,
    parent_id   INTEGER REFERENCES categories(id),
    is_visible  BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS brands (
    id          SERIAL PRIMARY KEY,
    name        VARCHAR(120) UNIQUE NOT NULL,
    description TEXT DEFAULT '',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS warehouses (
    id          SERIAL PRIMARY KEY,
    code        VARCHAR(32) UNIQUE NOT NULL,
    name        VARCHAR(120) NOT NULL,
    location    TEXT DEFAULT '',
    is_default  BOOLEAN NOT NULL DEFAULT FALSE,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 6. Products & Images
CREATE TABLE IF NOT EXISTS products (
    id                  SERIAL PRIMARY KEY,
    sku                 VARCHAR(64) UNIQUE NOT NULL,
    barcode             VARCHAR(128) UNIQUE,
    name                VARCHAR(200) NOT NULL,
    category_id         INTEGER REFERENCES categories(id),
    brand_id            INTEGER REFERENCES brands(id),
    purity              VARCHAR(32) DEFAULT '18K',
    weight_gram         NUMERIC(12,3) NOT NULL DEFAULT 0,
    purchase_price      BIGINT NOT NULL DEFAULT 0,
    sale_price          BIGINT NOT NULL DEFAULT 0,
    discount_percent    NUMERIC(5,2) NOT NULL DEFAULT 0,
    special_offer       BOOLEAN NOT NULL DEFAULT FALSE,
    min_stock           NUMERIC(12,3) NOT NULL DEFAULT 1,
    total_stock         NUMERIC(12,3) NOT NULL DEFAULT 0,
    unit                VARCHAR(32) NOT NULL DEFAULT 'عدد',
    description         TEXT DEFAULT '',
    image_url           VARCHAR(500),
    show_in_storefront  BOOLEAN NOT NULL DEFAULT TRUE,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    version             INTEGER NOT NULL DEFAULT 1,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS product_images (
    id          SERIAL PRIMARY KEY,
    product_id  INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    file_path   VARCHAR(500) NOT NULL,
    is_primary  BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order  INTEGER NOT NULL DEFAULT 0,
    sha256      VARCHAR(64),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS warehouse_stocks (
    id              SERIAL PRIMARY KEY,
    warehouse_id    INTEGER NOT NULL REFERENCES warehouses(id),
    product_id      INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    quantity        NUMERIC(12,3) NOT NULL DEFAULT 0,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(warehouse_id, product_id)
);

CREATE TABLE IF NOT EXISTS stock_movements (
    id                  SERIAL PRIMARY KEY,
    product_id          INTEGER NOT NULL REFERENCES products(id),
    warehouse_id        INTEGER NOT NULL REFERENCES warehouses(id),
    target_warehouse_id INTEGER REFERENCES warehouses(id),
    movement_type       VARCHAR(32) NOT NULL, -- IN, OUT, RETURN, TRANSFER, ADJUST, SALE, PURCHASE
    quantity            NUMERIC(12,3) NOT NULL,
    balance_after       NUMERIC(12,3) NOT NULL,
    reference_type      VARCHAR(40),
    reference_id        INTEGER,
    note                TEXT DEFAULT '',
    created_by          INTEGER REFERENCES users(id),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 7. Customers (CRM)
CREATE TABLE IF NOT EXISTS customers (
    id              SERIAL PRIMARY KEY,
    code            VARCHAR(32) UNIQUE NOT NULL,
    full_name       VARCHAR(160) NOT NULL,
    phone           VARCHAR(40),
    mobile          VARCHAR(40),
    national_id     VARCHAR(32),
    address         TEXT DEFAULT '',
    customer_group  VARCHAR(60) NOT NULL DEFAULT 'عادی',
    credit_limit    BIGINT NOT NULL DEFAULT 0,
    balance         BIGINT NOT NULL DEFAULT 0, -- positive = debtor (owes ONYX), negative = creditor
    notes           TEXT DEFAULT '',
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 8. Double-Entry Accounting
CREATE TABLE IF NOT EXISTS accounts (
    id              SERIAL PRIMARY KEY,
    code            VARCHAR(32) UNIQUE NOT NULL,
    name            VARCHAR(150) NOT NULL,
    account_type    VARCHAR(32) NOT NULL, -- ASSET, LIABILITY, EQUITY, REVENUE, EXPENSE
    parent_id       INTEGER REFERENCES accounts(id),
    level           SMALLINT NOT NULL DEFAULT 1, -- 1=کل, 2=معین, 3=تفصیلی
    is_cash_bank    BOOLEAN NOT NULL DEFAULT FALSE,
    bank_account_no VARCHAR(64),
    is_system       BOOLEAN NOT NULL DEFAULT FALSE,
    balance         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS journal_entries (
    id              SERIAL PRIMARY KEY,
    entry_no        VARCHAR(40) UNIQUE NOT NULL,
    entry_date      TIMESTAMPTZ NOT NULL,
    jalali_date     VARCHAR(20) NOT NULL,
    description     TEXT NOT NULL,
    source_type     VARCHAR(40), -- INVOICE, PAYMENT, EXPENSE, CHECK, MANUAL, RETURN
    source_id       INTEGER,
    total_debit     BIGINT NOT NULL DEFAULT 0,
    total_credit    BIGINT NOT NULL DEFAULT 0,
    status          VARCHAR(24) NOT NULL DEFAULT 'POSTED', -- DRAFT, POSTED, REVERSED
    created_by      INTEGER REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS journal_lines (
    id              SERIAL PRIMARY KEY,
    entry_id        INTEGER NOT NULL REFERENCES journal_entries(id) ON DELETE CASCADE,
    account_id      INTEGER NOT NULL REFERENCES accounts(id),
    customer_id     INTEGER REFERENCES customers(id),
    debit           BIGINT NOT NULL DEFAULT 0,
    credit          BIGINT NOT NULL DEFAULT 0,
    description     TEXT DEFAULT ''
);

CREATE TABLE IF NOT EXISTS payments (
    id              SERIAL PRIMARY KEY,
    payment_no      VARCHAR(40) UNIQUE NOT NULL,
    direction       VARCHAR(16) NOT NULL, -- RECEIPT, PAYMENT
    method          VARCHAR(24) NOT NULL, -- CASH, BANK, CARD, CHECK
    account_id      INTEGER NOT NULL REFERENCES accounts(id),
    customer_id     INTEGER REFERENCES customers(id),
    invoice_id      INTEGER,
    amount          BIGINT NOT NULL,
    reference_no    VARCHAR(100),
    jalali_date     VARCHAR(20) NOT NULL,
    note            TEXT DEFAULT '',
    journal_entry_id INTEGER REFERENCES journal_entries(id),
    created_by      INTEGER REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS checks (
    id              SERIAL PRIMARY KEY,
    check_no        VARCHAR(64) NOT NULL,
    sayyad_id       VARCHAR(32),
    direction       VARCHAR(16) NOT NULL, -- RECEIVED, ISSUED
    bank_name       VARCHAR(100) NOT NULL,
    amount          BIGINT NOT NULL,
    due_date_jalali VARCHAR(20) NOT NULL,
    due_date_iso    DATE NOT NULL,
    customer_id     INTEGER REFERENCES customers(id),
    account_id      INTEGER REFERENCES accounts(id),
    status          VARCHAR(24) NOT NULL DEFAULT 'PENDING', -- PENDING, CLEARED, BOUNCED, RETURNED, CANCELLED
    note            TEXT DEFAULT '',
    created_by      INTEGER REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 9. Anti-Fraud Invoices & Versions
CREATE TABLE IF NOT EXISTS invoices (
    id                  SERIAL PRIMARY KEY,
    invoice_uid         UUID UNIQUE NOT NULL DEFAULT gen_random_uuid(),
    invoice_number      VARCHAR(48) UNIQUE NOT NULL,
    invoice_type        VARCHAR(24) NOT NULL, -- SALE, PROFORMA, PURCHASE, RETURN
    is_official         BOOLEAN NOT NULL DEFAULT TRUE,
    status              VARCHAR(24) NOT NULL DEFAULT 'FINAL', -- FINAL, REVISED, VOIDED
    customer_id         INTEGER REFERENCES customers(id),
    customer_snapshot   JSONB NOT NULL DEFAULT '{}'::jsonb,
    warehouse_id        INTEGER REFERENCES warehouses(id),
    issued_at           TIMESTAMPTZ NOT NULL,
    jalali_datetime     VARCHAR(32) NOT NULL,
    subtotal            BIGINT NOT NULL DEFAULT 0,
    discount_amount     BIGINT NOT NULL DEFAULT 0,
    tax_amount          BIGINT NOT NULL DEFAULT 0,
    total_amount        BIGINT NOT NULL DEFAULT 0,
    paid_amount         BIGINT NOT NULL DEFAULT 0,
    remaining_amount    BIGINT NOT NULL DEFAULT 0,
    notes               TEXT DEFAULT '',
    void_reason         TEXT,
    voided_at           TIMESTAMPTZ,
    voided_by           INTEGER REFERENCES users(id),
    version_no          INTEGER NOT NULL DEFAULT 1,
    payload_hash        VARCHAR(64) NOT NULL,
    digital_signature   TEXT NOT NULL,
    verification_code   VARCHAR(64) UNIQUE NOT NULL,
    key_id              VARCHAR(32) NOT NULL,
    idempotency_key     VARCHAR(100) UNIQUE,
    issuer_user_id      INTEGER NOT NULL REFERENCES users(id),
    issuer_name         VARCHAR(150) NOT NULL,
    device_id           INTEGER REFERENCES devices(id),
    journal_entry_id    INTEGER REFERENCES journal_entries(id),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS invoice_items (
    id              SERIAL PRIMARY KEY,
    invoice_id      INTEGER NOT NULL REFERENCES invoices(id) ON DELETE CASCADE,
    product_id      INTEGER REFERENCES products(id),
    sku             VARCHAR(64) NOT NULL,
    product_name    VARCHAR(200) NOT NULL,
    weight_gram     NUMERIC(12,3) NOT NULL DEFAULT 0,
    purity          VARCHAR(32) DEFAULT '18K',
    quantity        NUMERIC(12,3) NOT NULL,
    unit_price      BIGINT NOT NULL,
    discount_amount BIGINT NOT NULL DEFAULT 0,
    line_total      BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS invoice_versions (
    id                  SERIAL PRIMARY KEY,
    invoice_id          INTEGER NOT NULL REFERENCES invoices(id) ON DELETE CASCADE,
    version_no          INTEGER NOT NULL,
    action              VARCHAR(24) NOT NULL, -- CREATED, REVISED, VOIDED
    snapshot_json       JSONB NOT NULL,
    payload_hash        VARCHAR(64) NOT NULL,
    digital_signature   TEXT NOT NULL,
    reason              TEXT DEFAULT '',
    actor_user_id       INTEGER NOT NULL REFERENCES users(id),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 10. Excel Import Jobs & Staged Rows
CREATE TABLE IF NOT EXISTS excel_import_jobs (
    id              SERIAL PRIMARY KEY,
    filename        VARCHAR(255) NOT NULL,
    status          VARCHAR(24) NOT NULL DEFAULT 'PREVIEW', -- PREVIEW, COMMITTED, CANCELLED
    warehouse_id    INTEGER REFERENCES warehouses(id),
    summary_json    JSONB NOT NULL DEFAULT '{}'::jsonb,
    staged_rows     JSONB NOT NULL DEFAULT '[]'::jsonb,
    errors_json     JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_by      INTEGER REFERENCES users(id),
    committed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 11. Online Storefront Orders
CREATE TABLE IF NOT EXISTS storefront_orders (
    id              SERIAL PRIMARY KEY,
    order_number    VARCHAR(40) UNIQUE NOT NULL,
    customer_name   VARCHAR(150) NOT NULL,
    customer_phone  VARCHAR(40) NOT NULL,
    customer_address TEXT DEFAULT '',
    note            TEXT DEFAULT '',
    status          VARCHAR(24) NOT NULL DEFAULT 'NEW', -- NEW, CONFIRMED, INVOICED, CANCELLED
    total_amount    BIGINT NOT NULL DEFAULT 0,
    linked_invoice_id INTEGER REFERENCES invoices(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS storefront_order_items (
    id              SERIAL PRIMARY KEY,
    order_id        INTEGER NOT NULL REFERENCES storefront_orders(id) ON DELETE CASCADE,
    product_id      INTEGER NOT NULL REFERENCES products(id),
    product_name    VARCHAR(200) NOT NULL,
    quantity        NUMERIC(12,3) NOT NULL,
    unit_price      BIGINT NOT NULL,
    line_total      BIGINT NOT NULL
);

-- 12. Multi-Device Sync Events, Audit Logs & Backups
CREATE TABLE IF NOT EXISTS sync_events (
    seq             BIGSERIAL PRIMARY KEY,
    entity_type     VARCHAR(40) NOT NULL,
    entity_id       VARCHAR(64) NOT NULL,
    operation       VARCHAR(24) NOT NULL, -- UPSERT, DELETE, VOID
    payload_json    JSONB NOT NULL DEFAULT '{}'::jsonb,
    device_uuid     VARCHAR(100),
    user_id         INTEGER REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS audit_logs (
    id              SERIAL PRIMARY KEY,
    user_id         INTEGER REFERENCES users(id),
    username        VARCHAR(64),
    device_uuid     VARCHAR(100),
    action          VARCHAR(80) NOT NULL,
    entity_type     VARCHAR(48),
    entity_id       VARCHAR(64),
    details_json    JSONB NOT NULL DEFAULT '{}'::jsonb,
    ip_address      VARCHAR(64),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS backup_records (
    id              SERIAL PRIMARY KEY,
    filename        VARCHAR(255) UNIQUE NOT NULL,
    backup_type     VARCHAR(24) NOT NULL, -- MANUAL, AUTO
    size_bytes      BIGINT NOT NULL,
    sha256          VARCHAR(64) NOT NULL,
    encrypted       BOOLEAN NOT NULL DEFAULT TRUE,
    created_by      INTEGER REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Indexes
CREATE INDEX IF NOT EXISTS idx_products_barcode ON products(barcode);
CREATE INDEX IF NOT EXISTS idx_products_category ON products(category_id);
CREATE INDEX IF NOT EXISTS idx_invoices_number ON invoices(invoice_number);
CREATE INDEX IF NOT EXISTS idx_invoices_verification ON invoices(verification_code);
CREATE INDEX IF NOT EXISTS idx_journal_lines_account ON journal_lines(account_id);
CREATE INDEX IF NOT EXISTS idx_journal_lines_customer ON journal_lines(customer_id);
CREATE INDEX IF NOT EXISTS idx_sync_events_entity ON sync_events(entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_created ON audit_logs(created_at DESC);
