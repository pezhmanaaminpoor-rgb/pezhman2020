# ONYX System Architecture

**Client:** ONYX - OMID GOLD & JEWELRY  
**Architect & Developer:** Pezhman Aminpour  
**Version:** 1.0.0

## High-Level Architecture

```mermaid
flowchart TD
    subgraph Clients["Clients (Persian RTL · Black & Gold)"]
        A["Android App (Kotlin / Compose / Room / CameraX / ML Kit)"]
        W["Web Storefront (/), Verification (/verify), Admin (/admin)"]
    end

    subgraph Edge["Gateway & Security"]
        N["Nginx Reverse Proxy (TLS / HTTPS)"]
    end

    subgraph Core["FastAPI Central Backend"]
        API["RESTful API (/api/v1)"]
        WS["WebSocket Real-Time Sync (/api/v1/ws)"]
        SEC["JWT + Refresh + RBAC (6 Roles) + Device Revocation"]
        SIGN["Ed25519 + SHA-256 Anti-Fraud Invoice Signer"]
        XL["Excel Parser & Image Extractor (Anchored + Cell Images)"]
        ACC["Double-Entry Accounting Engine"]
        BKP["Fernet Encrypted Backup & Restore"]
    end

    subgraph Data["Persistent Storage"]
        PG[("PostgreSQL 16 (Central Relational DB)")]
        RD[("Redis 7 (Cache / PubSub)")]
        FS[("Uploads / Encrypted Backups / Ed25519 Keys")]
    end

    A --> N
    W --> N
    N --> API
    N --> WS
    API --> SEC
    API --> SIGN
    API --> XL
    API --> ACC
    API --> BKP
    API --> PG
    API --> FS
    WS --> RD
    WS --> PG
```

## Critical Guarantees

1. **Strict Double-Entry Accounting:** Every posted journal entry enforces `SUM(debit) == SUM(credit)`. Invoice issuance, receipts, payments, expenses, returns, and check clearances automatically generate balanced journal entries and synchronize customer AR/AP balances.
2. **Anti-Fraud Invoice Verification:** On invoice finalization, a canonical UTC JSON payload is hashed with `SHA-256` and signed with a persistent server-side `Ed25519` private key. The QR code links to `/verify/{verification_code}`, which performs live server-side recomputation and signature validation. Tampering with any invoice field in the database causes `authentic=false, tampered=true`.
3. **Excel Import with Strict Image Binding:** Parses `.xlsx` (`xl/drawings/drawing*.xml` floating anchors and `xl/cellimages.xml` / `xl/media/` embedded media) and `.xls`. Images spanning multiple rows ambiguously are NEVER guessed; they are separated into `unmatched_images` for manager review.
4. **Multi-Device Sync & Offline Resilience:** Every state change appends to `sync_events` and broadcasts via WebSocket. Android caches products in Room and queues offline mutations with unique `idempotency_key`s. Replaying mutations never double-issues invoices or double-deducts stock. Optimistic `version` checks report `CONFLICT` on stale updates.
5. **Security & Lost-Device Revocation:** Passwords use `bcrypt` (cost 12). Access tokens expire in 60 minutes; refresh tokens are stored as SHA-256 hashes in `user_sessions`. Revoking a device instantly invalidates all associated sessions.
