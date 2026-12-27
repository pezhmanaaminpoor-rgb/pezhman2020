import base64
import hashlib
import json
import secrets
from datetime import timedelta
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import bcrypt
import jwt
from cryptography.exceptions import InvalidSignature
from cryptography.fernet import Fernet
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import (
    Ed25519PrivateKey,
    Ed25519PublicKey,
)

from app.core.config import settings
from app.core.jalali import utcnow

# Canonical Role-Based Access Control (RBAC) Matrix
ROLE_DEFINITIONS: List[Dict[str, Any]] = [
    {
        "code": "SUPER_ADMIN",
        "title_fa": "مدیر کل",
        "permissions": ["*"],
    },
    {
        "code": "STORE_MANAGER",
        "title_fa": "مدیر فروشگاه",
        "permissions": [
            "dashboard.view",
            "accounting.view",
            "accounting.write",
            "invoice.view",
            "invoice.create",
            "invoice.revise",
            "invoice.void",
            "inventory.view",
            "inventory.write",
            "inventory.import",
            "customer.view",
            "customer.write",
            "storefront.manage",
            "reports.view",
            "reports.export",
            "devices.view",
            "users.view",
            "backup.view",
            "sync.use",
        ],
    },
    {
        "code": "ACCOUNTANT",
        "title_fa": "حسابدار",
        "permissions": [
            "dashboard.view",
            "accounting.view",
            "accounting.write",
            "invoice.view",
            "invoice.create",
            "invoice.revise",
            "customer.view",
            "customer.write",
            "inventory.view",
            "reports.view",
            "reports.export",
            "sync.use",
        ],
    },
    {
        "code": "SELLER",
        "title_fa": "فروشنده",
        "permissions": [
            "dashboard.view",
            "invoice.view",
            "invoice.create",
            "inventory.view",
            "customer.view",
            "customer.write",
            "storefront.view",
            "sync.use",
        ],
    },
    {
        "code": "WAREHOUSE_KEEPER",
        "title_fa": "انباردار",
        "permissions": [
            "dashboard.view",
            "inventory.view",
            "inventory.write",
            "inventory.import",
            "sync.use",
        ],
    },
    {
        "code": "OPERATOR",
        "title_fa": "اپراتور",
        "permissions": [
            "dashboard.view",
            "invoice.view",
            "inventory.view",
            "customer.view",
            "storefront.view",
            "sync.use",
        ],
    },
]


def has_permission(permissions: List[str], required: str) -> bool:
    if "*" in permissions:
        return True
    if required in permissions:
        return True
    prefix = required.split(".")[0]
    return f"{prefix}.*" in permissions


# ── Passwords ─────────────────────────────────────────────────────────────────
def hash_password(plain: str) -> str:
    salt = bcrypt.gensalt(rounds=12)
    return bcrypt.hashpw(plain.encode("utf-8"), salt).decode("utf-8")


def verify_password(plain: str, hashed: str) -> bool:
    try:
        return bcrypt.checkpw(plain.encode("utf-8"), hashed.encode("utf-8"))
    except Exception:
        return False


def hash_token(raw_token: str) -> str:
    return hashlib.sha256(raw_token.encode("utf-8")).hexdigest()


# ── JWT Access / Refresh ──────────────────────────────────────────────────────
def create_access_token(
    user_id: int,
    username: str,
    role_code: str,
    permissions: List[str],
    device_uuid: Optional[str] = None,
    session_id: Optional[int] = None,
) -> str:
    now = utcnow()
    payload = {
        "sub": str(user_id),
        "username": username,
        "role": role_code,
        "perms": permissions,
        "device_uuid": device_uuid,
        "sid": session_id,
        "type": "access",
        "iat": int(now.timestamp()),
        "exp": int((now + timedelta(minutes=settings.ACCESS_TOKEN_EXPIRE_MINUTES)).timestamp()),
    }
    return jwt.encode(payload, settings.SECRET_KEY, algorithm=settings.JWT_ALGORITHM)


def create_refresh_token() -> Tuple[str, str]:
    raw = secrets.token_urlsafe(48)
    return raw, hash_token(raw)


def decode_access_token(token: str) -> Dict[str, Any]:
    return jwt.decode(token, settings.SECRET_KEY, algorithms=[settings.JWT_ALGORITHM])


# ── Ed25519 Anti-Fraud Invoice Digital Signatures ─────────────────────────────
class InvoiceSigner:
    """Manages persistent Ed25519 signing keys for server-side invoice authentication."""

    def __init__(self, keys_dir: Path | None = None):
        self.keys_dir = keys_dir or settings.KEYS_DIR
        self.keys_dir.mkdir(parents=True, exist_ok=True)
        self.priv_path = self.keys_dir / "invoice_ed25519_private.pem"
        self.pub_path = self.keys_dir / "invoice_ed25519_public.pem"
        self._private_key, self._public_key = self._load_or_create_keys()
        pub_bytes = self._public_key.public_bytes(
            encoding=serialization.Encoding.Raw,
            format=serialization.PublicFormat.Raw,
        )
        self.key_id = hashlib.sha256(pub_bytes).hexdigest()[:16]

    def _load_or_create_keys(self) -> Tuple[Ed25519PrivateKey, Ed25519PublicKey]:
        if self.priv_path.exists() and self.pub_path.exists():
            priv = serialization.load_pem_private_key(self.priv_path.read_bytes(), password=None)
            pub = serialization.load_pem_public_key(self.pub_path.read_bytes())
            if isinstance(priv, Ed25519PrivateKey) and isinstance(pub, Ed25519PublicKey):
                return priv, pub

        priv = Ed25519PrivateKey.generate()
        pub = priv.public_key()
        self.priv_path.write_bytes(
            priv.private_bytes(
                encoding=serialization.Encoding.PEM,
                format=serialization.PrivateFormat.PKCS8,
                encryption_algorithm=serialization.NoEncryption(),
            )
        )
        self.pub_path.write_bytes(
            pub.public_bytes(
                encoding=serialization.Encoding.PEM,
                format=serialization.PublicFormat.SubjectPublicKeyInfo,
            )
        )
        try:
            self.priv_path.chmod(0o600)
        except OSError:
            pass
        return priv, pub

    @staticmethod
    def canonical_payload_bytes(payload: Dict[str, Any]) -> bytes:
        return json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")

    def compute_hash(self, payload: Dict[str, Any]) -> str:
        return hashlib.sha256(self.canonical_payload_bytes(payload)).hexdigest()

    def sign(self, payload_hash: str) -> str:
        sig = self._private_key.sign(payload_hash.encode("utf-8"))
        return base64.b64encode(sig).decode("ascii")

    def verify(self, payload_hash: str, signature_b64: str) -> bool:
        try:
            sig = base64.b64decode(signature_b64.encode("ascii"))
            self._public_key.verify(sig, payload_hash.encode("utf-8"))
            return True
        except (InvalidSignature, ValueError, TypeError):
            return False

    def public_key_pem(self) -> str:
        return self.pub_path.read_text(encoding="utf-8")


_signer: Optional[InvoiceSigner] = None


def get_invoice_signer() -> InvoiceSigner:
    global _signer
    if _signer is None:
        _signer = InvoiceSigner()
    return _signer


# ── Encrypted Backups (Fernet AES-CBC + HMAC-SHA256) ──────────────────────────
def get_backup_fernet() -> Fernet:
    key_file = settings.KEYS_DIR / "backup.key"
    if settings.BACKUP_ENCRYPTION_KEY:
        raw = settings.BACKUP_ENCRYPTION_KEY.encode("utf-8")
        try:
            return Fernet(raw)
        except Exception:
            derived = base64.urlsafe_b64encode(hashlib.sha256(raw).digest())
            return Fernet(derived)
    if key_file.exists():
        return Fernet(key_file.read_bytes().strip())
    generated = Fernet.generate_key()
    key_file.write_bytes(generated)
    try:
        key_file.chmod(0o600)
    except OSError:
        pass
    return Fernet(generated)
