import asyncio
import json
from typing import Any, Dict, List, Optional, Set
from fastapi import WebSocket
from sqlalchemy.orm import Session

from app.models.entities import SyncEvent


class SyncConnectionManager:
    """Manages active WebSocket connections for multi-device real-time sync."""

    def __init__(self) -> None:
        self.active: Set[WebSocket] = set()
        self.device_map: Dict[WebSocket, str] = {}

    async def connect(self, ws: WebSocket, device_uuid: str = "") -> None:
        await ws.accept()
        self.active.add(ws)
        self.device_map[ws] = device_uuid

    def disconnect(self, ws: WebSocket) -> None:
        self.active.discard(ws)
        self.device_map.pop(ws, None)

    async def broadcast(self, message: Dict[str, Any]) -> None:
        if not self.active:
            return
        text = json.dumps(message, ensure_ascii=False, default=str)
        dead: List[WebSocket] = []
        for ws in list(self.active):
            try:
                await ws.send_text(text)
            except Exception:
                dead.append(ws)
        for ws in dead:
            self.disconnect(ws)

    def broadcast_sync(self, message: Dict[str, Any]) -> None:
        """Best-effort broadcast from synchronous FastAPI handlers."""
        try:
            loop = asyncio.get_running_loop()
            loop.create_task(self.broadcast(message))
        except RuntimeError:
            pass

    @property
    def connected_devices(self) -> List[str]:
        return [d for d in self.device_map.values() if d]


ws_manager = SyncConnectionManager()


def emit_sync_event(
    db: Session,
    entity_type: str,
    entity_id: str | int,
    operation: str,
    payload: Dict[str, Any],
    device_uuid: Optional[str] = None,
    user_id: Optional[int] = None,
) -> SyncEvent:
    ev = SyncEvent(
        entity_type=entity_type,
        entity_id=str(entity_id),
        operation=operation,
        payload_json=payload,
        device_uuid=device_uuid,
        user_id=user_id,
    )
    db.add(ev)
    db.flush()
    ws_manager.broadcast_sync(
        {
            "type": "sync_event",
            "seq": ev.seq,
            "entity_type": entity_type,
            "entity_id": str(entity_id),
            "operation": operation,
            "payload": payload,
            "device_uuid": device_uuid,
            "created_at": ev.created_at.isoformat() if ev.created_at else None,
        }
    )
    return ev
