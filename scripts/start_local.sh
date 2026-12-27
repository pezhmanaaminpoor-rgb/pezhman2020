#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
echo "=== Starting ONYX Backend on :8000 ==="
(cd "$ROOT/backend" && .venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8000) &
BACK_PID=$!
echo "=== Starting ONYX Web Storefront & Admin on :5173 ==="
(cd "$ROOT/web" && npm run dev) &
WEB_PID=$!
trap "kill $BACK_PID $WEB_PID 2>/dev/null || true" EXIT
wait
