from dataclasses import dataclass
from typing import Callable, List, Optional

import jwt
from fastapi import Depends, Header, HTTPException, Request, status
from sqlalchemy.orm import Session

from app.core.jalali import utcnow
from app.core.security import decode_access_token, has_permission
from app.db.database import get_db
from app.models.entities import AuditLog, Device, User, UserSession


@dataclass
class AuthContext:
    user: User
    role_code: str
    permissions: List[str]
    device_uuid: Optional[str] = None
    session_id: Optional[int] = None


def get_current_auth(
    request: Request,
    authorization: Optional[str] = Header(default=None),
    x_device_uuid: Optional[str] = Header(default=None),
    db: Session = Depends(get_db),
) -> AuthContext:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="توکن احراز هویت ارسال نشده است.",
        )
    token = authorization.split(" ", 1)[1].strip()
    try:
        payload = decode_access_token(token)
    except jwt.ExpiredSignatureError:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="نشست کاربری منقضی شده است.")
    except jwt.InvalidTokenError:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="توکن نامعتبر است.")

    user_id = int(payload.get("sub", 0))
    user = db.query(User).filter(User.id == user_id).first()
    if not user or not user.is_active:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="حساب کاربری غیرفعال یا یافت نشد.")

    session_id = payload.get("sid")
    if session_id:
        sess = db.query(UserSession).filter(UserSession.id == session_id).first()
        if not sess or sess.is_revoked:
            raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="این نشست ابطال شده است.")

    device_uuid = x_device_uuid or payload.get("device_uuid")
    if device_uuid:
        dev = db.query(Device).filter(Device.device_uuid == device_uuid).first()
        if dev:
            if dev.is_revoked or not dev.is_authorized:
                raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="دسترسی این دستگاه مسدود شده است.")
            dev.last_seen_at = utcnow()
            db.flush()

    perms = list(user.role.permissions or [])
    return AuthContext(
        user=user,
        role_code=user.role.code,
        permissions=perms,
        device_uuid=device_uuid,
        session_id=session_id,
    )


def require_permission(permission: str) -> Callable:
    def dependency(auth: AuthContext = Depends(get_current_auth)) -> AuthContext:
        if not has_permission(auth.permissions, permission):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"شما مجوز لازم ({permission}) برای انجام این عملیات را ندارید.",
            )
        return auth

    return dependency


def record_audit(
    db: Session,
    action: str,
    entity_type: str = "",
    entity_id: str = "",
    details: dict | None = None,
    auth: AuthContext | None = None,
    ip_address: str = "",
) -> None:
    db.add(
        AuditLog(
            user_id=auth.user.id if auth else None,
            username=auth.user.username if auth else "",
            device_uuid=auth.device_uuid if auth else "",
            action=action,
            entity_type=entity_type,
            entity_id=str(entity_id) if entity_id else "",
            details_json=details or {},
            ip_address=ip_address,
        )
    )
