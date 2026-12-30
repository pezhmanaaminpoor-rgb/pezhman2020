from sqlalchemy import Engine, inspect, text

# Safe idempotent column migrations so existing onyx.db / PostgreSQL DBs upgrade seamlessly
COLUMN_MIGRATIONS = {
    "store_settings": [
        ("gold_rate_18k", "BIGINT NOT NULL DEFAULT 5500000"),
        ("mazaneh_rate", "BIGINT NOT NULL DEFAULT 23824900"),
        ("default_profit_percent", "REAL NOT NULL DEFAULT 7.0"),
        ("vat_on_ojrat_only", "BOOLEAN NOT NULL DEFAULT 1"),
    ],
    "products": [
        ("stone_weight_gram", "REAL NOT NULL DEFAULT 0.0"),
        ("ojrat_type", "VARCHAR(16) NOT NULL DEFAULT 'PERCENT'"),
        ("ojrat_value", "REAL NOT NULL DEFAULT 0.0"),
        ("profit_percent", "REAL NOT NULL DEFAULT 7.0"),
        ("use_live_gold_price", "BOOLEAN NOT NULL DEFAULT 0"),
    ],
    "customers": [
        ("gold_balance_gram", "REAL NOT NULL DEFAULT 0.0"),
    ],
    "invoices": [
        ("gold_rate_18k", "BIGINT NOT NULL DEFAULT 0"),
        ("trade_in_weight_gram", "REAL NOT NULL DEFAULT 0.0"),
        ("trade_in_purity", "VARCHAR(16) NOT NULL DEFAULT '18K'"),
        ("trade_in_price_per_gram", "BIGINT NOT NULL DEFAULT 0"),
        ("trade_in_amount", "BIGINT NOT NULL DEFAULT 0"),
        ("cash_paid", "BIGINT NOT NULL DEFAULT 0"),
        ("card_paid", "BIGINT NOT NULL DEFAULT 0"),
        ("payment_method", "VARCHAR(32) NOT NULL DEFAULT 'CASH'"),
    ],
    "invoice_items": [
        ("stone_weight_gram", "REAL NOT NULL DEFAULT 0.0"),
        ("ojrat_type", "VARCHAR(16) NOT NULL DEFAULT 'PERCENT'"),
        ("ojrat_value", "REAL NOT NULL DEFAULT 0.0"),
        ("ojrat_amount", "BIGINT NOT NULL DEFAULT 0"),
        ("profit_percent", "REAL NOT NULL DEFAULT 0.0"),
        ("profit_amount", "BIGINT NOT NULL DEFAULT 0"),
        ("gold_base_amount", "BIGINT NOT NULL DEFAULT 0"),
        ("tax_amount", "BIGINT NOT NULL DEFAULT 0"),
    ],
}


def ensure_schema_migrations(engine: Engine) -> None:
    insp = inspect(engine)
    existing_tables = set(insp.get_table_names())
    is_pg = engine.dialect.name.startswith("postgres")

    with engine.begin() as conn:
        for table, cols in COLUMN_MIGRATIONS.items():
            if table not in existing_tables:
                continue
            existing_cols = {c["name"] for c in insp.get_columns(table)}
            for col_name, col_def in cols:
                if col_name not in existing_cols:
                    ddl_def = col_def
                    if is_pg:
                        ddl_def = ddl_def.replace("BOOLEAN NOT NULL DEFAULT 1", "BOOLEAN NOT NULL DEFAULT TRUE")
                        ddl_def = ddl_def.replace("BOOLEAN NOT NULL DEFAULT 0", "BOOLEAN NOT NULL DEFAULT FALSE")
                        ddl_def = ddl_def.replace("REAL", "DOUBLE PRECISION")
                    conn.execute(text(f"ALTER TABLE {table} ADD COLUMN {col_name} {ddl_def}"))
