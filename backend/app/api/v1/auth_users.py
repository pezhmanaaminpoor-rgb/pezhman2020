from datetime import timedelta
from typing import List, Optional

from fastapi import APIRouter, Depends, HTTPException, Request, status
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.core.config import settings
from app.core.deps import AuthContext, get_current_auth, record_audit, require_permission
from app.core.jalali import utcnow
from app.core.security import (
    create_access_token,
    create_refresh_token,
    get_invoice_signer,
    hash_password,
    hash_token,
    verify_password,
)
from app.db.database import get_db
from app.models.entities import AuditLog, Device, Role, StoreSetting, User, UserSession
from app.services.gold_service import gram_18k_to_mazaneh, mazaneh_to_gram_18k
from app.services.sync_service import emit_sync_event

router = APIRouter(tags=["Auth, Users & Devices"])


class LoginRequest(BaseModel):
    username: str
    password: str
    device_uuid: Optional[str] = None
    device_name: Optional[str] = "دستگاه وب / اندروید"
    platform: Optional[str] = "web"
    app_version: Optional[str] = "1.0.0"


class RefreshRequest(BaseModel):
    refresh_token: str


class UserCreate(BaseModel):
    username: str = Field(min_length=3, max_length=64)
    full_name: str = Field(min_length=2, max_length=150)
    password: str = Field(min_length=6, max_length=128)
    role_code: str
    phone: str = ""
    email: str = ""


class UserUpdate(BaseModel):
    full_name: Optional[str] = None
    phone: Optional[str] = None
    email: Optional[str] = None
    role_code: Optional[str] = None
    is_active: Optional[bool] = None
    password: Optional[str] = None


class StoreSettingUpdate(BaseModel):
    store_name: Optional[str] = None
    subtitle: Optional[str] = None
    phone: Optional[str] = None
    address: Optional[str] = None
    economic_code: Optional[str] = None
    national_id: Optional[str] = None
    postal_code: Optional[str] = None
    tax_rate_percent: Optional[float] = None
    gold_rate_18k: Optional[int] = None
    mazaneh_rate: Optional[int] = None
    default_profit_percent: Optional[float] = None
    vat_on_ojrat_only: Optional[bool] = None
    invoice_prefix: Optional[str] = None


class GoldRateUpdate(BaseModel):
    gold_rate_18k: Optional[int] = None
    mazaneh_rate: Optional[int] = None
    default_profit_percent: Optional[float] = None
    tax_rate_percent: Optional[float] = None
    vat_on_ojrat_only: Optional[bool] = None


class DeviceUpdate(BaseModel):
    device_name: Optional[str] = None
    is_authorized: Optional[bool] = None
    is_revoked: Optional[bool] = None
    permissions: Optional[List[str]] = None


@router.get("/about")
def about_application():
    signer = get_invoice_signer()
    return {
        "name": settings.APP_NAME,
        "brand": settings.BRAND_NAME,
        "subtitle": settings.BRAND_SUBTITLE,
        "version": settings.APP_VERSION,
        "developer": settings.DEVELOPER_NAME,
        "developer_role": "Software Architect & Developer",
        "developer_credit": settings.DEVELOPER_CREDIT,
        "calendar": "Jalali (شمسی)",
        "currency": "Iranian Toman (تومان)",
        "anti_fraud_key_id": signer.key_id,
        "anti_fraud_algorithm": "Ed25519 + SHA-256",
    }


@router.post("/auth/login")
def login(payload: LoginRequest, request: Request, db: Session = Depends(get_db)):
    user = db.query(User).filter(User.username == payload.username.strip()).first()
    if not user or not verify_password(payload.password, user.password_hash):
        record_audit(db, "LOGIN_FAILED", "user", payload.username, {"reason": "invalid_credentials"}, ip_address=request.client.host if request.client else "")
        db.commit()
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="نام کاربری یا رمز عبور نادرست است.")
    if not user.is_active:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="این حساب کاربری غیرفعال شده است.")

    device = None
    if payload.device_uuid:
        device = db.query(Device).filter(Device.device_uuid == payload.device_uuid).first()
        if device and device.is_revoked:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="این دستگاه مسدود شده است.")
        if not device:
            device = Device(
                device_uuid=payload.device_uuid,
                device_name=payload.device_name or "ONYX Device",
                platform=payload.platform or "android",
                app_version=payload.app_version or "1.0.0",
                user_id=user.id,
                is_authorized=True,
                is_revoked=False,
                last_seen_at=utcnow(),
            )
            db.add(device)
            db.flush()
        else:
            device.user_id = user.id
            device.last_seen_at = utcnow()
            if payload.device_name:
                device.device_name = payload.device_name

    raw_refresh, refresh_hash = create_refresh_token()
    session = UserSession(
        user_id=user.id,
        device_id=device.id if device else None,
        refresh_token_hash=refresh_hash,
        ip_address=request.client.host if request.client else "",
        user_agent=(request.headers.get("user-agent") or "")[:250],
        expires_at=utcnow() + timedelta(days=settings.REFRESH_TOKEN_EXPIRE_DAYS),
    )
    db.add(session)
    user.last_login_at = utcnow()
    db.flush()

    perms = list(user.role.permissions or [])
    access = create_access_token(
        user_id=user.id,
        username=user.username,
        role_code=user.role.code,
        permissions=perms,
        device_uuid=device.device_uuid if device else None,
        session_id=session.id,
    )
    record_audit(
        db,
        "LOGIN_SUCCESS",
        "user",
        str(user.id),
        {"device_uuid": device.device_uuid if device else None},
        ip_address=request.client.host if request.client else "",
    )
    db.commit()
    return {
        "access_token": access,
        "refresh_token": raw_refresh,
        "token_type": "bearer",
        "user": {
            "id": user.id,
            "username": user.username,
            "full_name": user.full_name,
            "role_code": user.role.code,
            "role_title": user.role.title_fa,
            "permissions": perms,
        },
        "device_uuid": device.device_uuid if device else None,
    }


@router.post("/auth/refresh")
def refresh_token(payload: RefreshRequest, db: Session = Depends(get_db)):
    th = hash_token(payload.refresh_token)
    sess = db.query(UserSession).filter(UserSession.refresh_token_hash == th).first()
    if not sess or sess.is_revoked:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="توکن تمدید نامعتبر یا ابطال شده است.")
    user = db.query(User).filter(User.id == sess.user_id).first()
    if not user or not user.is_active:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="کاربر غیرفعال است.")

    device_uuid = None
    if sess.device_id:
        dev = db.query(Device).filter(Device.id == sess.device_id).first()
        if dev and dev.is_revoked:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="دسترسی دستگاه مسدود است.")
        device_uuid = dev.device_uuid if dev else None

    perms = list(user.role.permissions or [])
    new_access = create_access_token(
        user_id=user.id,
        username=user.username,
        role_code=user.role.code,
        permissions=perms,
        device_uuid=device_uuid,
        session_id=sess.id,
    )
    return {"access_token": new_access, "token_type": "bearer"}


@router.post("/auth/logout")
def logout(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    if auth.session_id:
        sess = db.query(UserSession).filter(UserSession.id == auth.session_id).first()
        if sess:
            sess.is_revoked = True
    record_audit(db, "LOGOUT", "user", str(auth.user.id), auth=auth)
    db.commit()
    return {"status": "ok"}


@router.get("/auth/me")
def get_me(auth: AuthContext = Depends(get_current_auth)):
    return {
        "id": auth.user.id,
        "username": auth.user.username,
        "full_name": auth.user.full_name,
        "phone": auth.user.phone,
        "email": auth.user.email,
        "role_code": auth.user.role.code,
        "role_title": auth.user.role.title_fa,
        "permissions": auth.permissions,
        "device_uuid": auth.device_uuid,
    }


@router.get("/roles")
def list_roles(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    roles = db.query(Role).order_by(Role.id).all()
    return [
        {"id": r.id, "code": r.code, "title_fa": r.title_fa, "permissions": r.permissions}
        for r in roles
    ]


@router.get("/users")
def list_users(auth: AuthContext = Depends(require_permission("users.view")), db: Session = Depends(get_db)):
    users = db.query(User).order_by(User.id).all()
    return [
        {
            "id": u.id,
            "username": u.username,
            "full_name": u.full_name,
            "phone": u.phone,
            "email": u.email,
            "role_code": u.role.code,
            "role_title": u.role.title_fa,
            "is_active": u.is_active,
            "last_login_at": u.last_login_at.isoformat() if u.last_login_at else None,
        }
        for u in users
    ]


@router.post("/users", status_code=201)
def create_user(payload: UserCreate, auth: AuthContext = Depends(require_permission("users.write")), db: Session = Depends(get_db)):
    if db.query(User).filter(User.username == payload.username.strip()).first():
        raise HTTPException(status_code=400, detail="این نام کاربری قبلاً ثبت شده است.")
    role = db.query(Role).filter(Role.code == payload.role_code).first()
    if not role:
        raise HTTPException(status_code=400, detail="نقش کاربری نامعتبر است.")
    u = User(
        username=payload.username.strip(),
        full_name=payload.full_name.strip(),
        phone=payload.phone,
        email=payload.email,
        password_hash=hash_password(payload.password),
        role_id=role.id,
        is_active=True,
    )
    db.add(u)
    db.flush()
    record_audit(db, "USER_CREATED", "user", str(u.id), {"username": u.username, "role": role.code}, auth=auth)
    db.commit()
    return {"id": u.id, "username": u.username, "full_name": u.full_name, "role_code": role.code}


@router.patch("/users/{user_id}")
def update_user(user_id: int, payload: UserUpdate, auth: AuthContext = Depends(require_permission("users.write")), db: Session = Depends(get_db)):
    u = db.query(User).filter(User.id == user_id).first()
    if not u:
        raise HTTPException(status_code=404, detail="کاربر یافت نشد.")
    if payload.full_name is not None:
        u.full_name = payload.full_name
    if payload.phone is not None:
        u.phone = payload.phone
    if payload.email is not None:
        u.email = payload.email
    if payload.is_active is not None:
        u.is_active = payload.is_active
    if payload.role_code:
        role = db.query(Role).filter(Role.code == payload.role_code).first()
        if not role:
            raise HTTPException(status_code=400, detail="نقش نامعتبر است.")
        u.role_id = role.id
    if payload.password:
        u.password_hash = hash_password(payload.password)
    record_audit(db, "USER_UPDATED", "user", str(u.id), auth=auth)
    db.commit()
    return {"id": u.id, "is_active": u.is_active, "full_name": u.full_name}


@router.get("/devices")
def list_devices(auth: AuthContext = Depends(require_permission("devices.view")), db: Session = Depends(get_db)):
    devs = db.query(Device).order_by(Device.last_seen_at.desc().nullslast()).all()
    users = {u.id: u.full_name for u in db.query(User).all()}
    return [
        {
            "id": d.id,
            "device_uuid": d.device_uuid,
            "device_name": d.device_name,
            "platform": d.platform,
            "app_version": d.app_version,
            "user_name": users.get(d.user_id, "-"),
            "is_authorized": d.is_authorized,
            "is_revoked": d.is_revoked,
            "permissions": d.permissions,
            "last_seen_at": d.last_seen_at.isoformat() if d.last_seen_at else None,
            "last_sync_seq": d.last_sync_seq,
        }
        for d in devs
    ]


@router.patch("/devices/{device_id}")
def update_device(device_id: int, payload: DeviceUpdate, auth: AuthContext = Depends(require_permission("devices.manage")), db: Session = Depends(get_db)):
    d = db.query(Device).filter(Device.id == device_id).first()
    if not d:
        raise HTTPException(status_code=404, detail="دستگاه یافت نشد.")
    if payload.device_name is not None:
        d.device_name = payload.device_name
    if payload.is_authorized is not None:
        d.is_authorized = payload.is_authorized
    if payload.is_revoked is not None:
        d.is_revoked = payload.is_revoked
        if payload.is_revoked:
            # Immediately revoke all sessions belonging to the lost/blocked device
            db.query(UserSession).filter(UserSession.device_id == d.id).update({"is_revoked": True})
    if payload.permissions is not None:
        d.permissions = payload.permissions
    record_audit(db, "DEVICE_UPDATED", "device", str(d.id), {"is_revoked": d.is_revoked}, auth=auth)
    db.commit()
    return {"id": d.id, "is_authorized": d.is_authorized, "is_revoked": d.is_revoked}


@router.get("/settings")
def get_settings(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    s = db.query(StoreSetting).first()
    if not s:
        s = StoreSetting()
        db.add(s)
        db.commit()
        db.refresh(s)
    return {
        "store_name": s.store_name,
        "subtitle": s.subtitle,
        "phone": s.phone,
        "address": s.address,
        "economic_code": s.economic_code,
        "national_id": s.national_id,
        "postal_code": s.postal_code,
        "tax_rate_percent": s.tax_rate_percent,
        "gold_rate_18k": int(s.gold_rate_18k),
        "mazaneh_rate": int(s.mazaneh_rate),
        "default_profit_percent": s.default_profit_percent,
        "vat_on_ojrat_only": s.vat_on_ojrat_only,
        "currency_label": s.currency_label,
        "invoice_prefix": s.invoice_prefix,
        "developer_credit": s.developer_credit,
    }


@router.patch("/settings")
def update_settings(payload: StoreSettingUpdate, auth: AuthContext = Depends(require_permission("settings.write")), db: Session = Depends(get_db)):
    s = db.query(StoreSetting).first()
    if not s:
        s = StoreSetting()
        db.add(s)
        db.flush()
    data = payload.model_dump(exclude_unset=True)
    if "gold_rate_18k" in data and "mazaneh_rate" not in data and data["gold_rate_18k"]:
        data["mazaneh_rate"] = gram_18k_to_mazaneh(data["gold_rate_18k"])
    elif "mazaneh_rate" in data and "gold_rate_18k" not in data and data["mazaneh_rate"]:
        data["gold_rate_18k"] = mazaneh_to_gram_18k(data["mazaneh_rate"])
    for field, val in data.items():
        setattr(s, field, val)
    record_audit(db, "SETTINGS_UPDATED", "settings", "1", auth=auth)
    db.commit()
    return {"status": "ok"}


@router.get("/gold/rates")
def get_gold_rates(auth: AuthContext = Depends(get_current_auth), db: Session = Depends(get_db)):
    s = db.query(StoreSetting).first()
    if not s:
        s = StoreSetting()
        db.add(s)
        db.commit()
        db.refresh(s)
    return {
        "gold_rate_18k": int(s.gold_rate_18k),
        "mazaneh_rate": int(s.mazaneh_rate),
        "default_profit_percent": float(s.default_profit_percent),
        "tax_rate_percent": float(s.tax_rate_percent),
        "vat_on_ojrat_only": bool(s.vat_on_ojrat_only),
        "updated_at": s.updated_at.isoformat() if s.updated_at else None,
    }


@router.patch("/gold/rates")
def update_gold_rates(payload: GoldRateUpdate, auth: AuthContext = Depends(require_permission("inventory.write")), db: Session = Depends(get_db)):
    s = db.query(StoreSetting).first()
    if not s:
        s = StoreSetting()
        db.add(s)
        db.flush()
    data = payload.model_dump(exclude_unset=True)
    if data.get("gold_rate_18k") and not data.get("mazaneh_rate"):
        data["mazaneh_rate"] = gram_18k_to_mazaneh(int(data["gold_rate_18k"]))
    elif data.get("mazaneh_rate") and not data.get("gold_rate_18k"):
        data["gold_rate_18k"] = mazaneh_to_gram_18k(int(data["mazaneh_rate"]))
    for field, val in data.items():
        setattr(s, field, val)
    emit_sync_event(
        db,
        "gold_rates",
        "1",
        "UPSERT",
        {"gold_rate_18k": int(s.gold_rate_18k), "mazaneh_rate": int(s.mazaneh_rate)},
        auth.device_uuid,
        auth.user.id,
    )
    record_audit(db, "GOLD_RATE_UPDATED", "gold_rates", "1", {"gold_rate_18k": int(s.gold_rate_18k)}, auth=auth)
    db.commit()
    return {
        "gold_rate_18k": int(s.gold_rate_18k),
        "mazaneh_rate": int(s.mazaneh_rate),
        "default_profit_percent": float(s.default_profit_percent),
        "tax_rate_percent": float(s.tax_rate_percent),
        "vat_on_ojrat_only": bool(s.vat_on_ojrat_only),
    }


@router.get("/audit-logs")
def list_audit_logs(limit: int = 100, auth: AuthContext = Depends(require_permission("audit.view")), db: Session = Depends(get_db)):
    logs = db.query(AuditLog).order_by(AuditLog.id.desc()).limit(min(limit, 500)).all()
    return [
        {
            "id": l.id,
            "username": l.username,
            "device_uuid": l.device_uuid,
            "action": l.action,
            "entity_type": l.entity_type,
            "entity_id": l.entity_id,
            "details": l.details_json,
            "ip_address": l.ip_address,
            "created_at": l.created_at.isoformat() if l.created_at else None,
        }
        for l in logs
    ]
