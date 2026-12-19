#!/usr/bin/env bash
set -euo pipefail

# Uso:
#   ./scripts/stop.sh all             # Pára todos os microsserviços e liberta as portas
#   ./scripts/stop.sh smart-auth      # Pára apenas smart-auth e liberta a porta 8081

BASE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$BASE_DIR/config/.env.172.31.4.58"
RUN_DIR="$BASE_DIR/run"

if [[ -f "$ENV_FILE" ]]; then
  set -a
  source "$ENV_FILE"
  set +a
fi

TARGET="${1:-all}"

get_port() {
  case "$1" in
    smart-discovery) echo "${EUREKA_PORT:-8761}" ;;
    smart-gateway)   echo "${GATEWAY_PORT:-8080}" ;;
    smart-auth)      echo "${AUTH_PORT:-8081}" ;;
    smart-credit)    echo "${CREDIT_PORT:-8082}" ;;
    smart-payments)  echo "${PAYMENTS_PORT:-8083}" ;;
    *) echo "" ;;
  esac
}

stop_one() {
  local name="$1"
  local port
  port="$(get_port "$name")"
  if [[ -z "$port" ]]; then
    echo "[ERRO] Serviço desconhecido: $name"
    exit 1
  fi

  local pid_file="$RUN_DIR/${name}.pid"
  if [[ -f "$pid_file" ]]; then
    local pid
    pid="$(cat "$pid_file" 2>/dev/null || true)"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      echo "[STOP] A parar $name (PID $pid)..."
      kill "$pid" 2>/dev/null || true
      sleep 1
      kill -9 "$pid" 2>/dev/null || true
    fi
    rm -f "$pid_file"
  fi

  local pids=""
  if command -v lsof >/dev/null 2>&1; then
    pids="$(lsof -ti tcp:"$port" 2>/dev/null || true)"
  elif command -v fuser >/dev/null 2>&1; then
    pids="$(fuser "${port}/tcp" 2>/dev/null || true)"
  elif command -v ss >/dev/null 2>&1; then
    pids="$(ss -tulpn 2>/dev/null | grep -E ":${port}\b" | grep -oE 'pid=[0-9]+' | cut -d= -f2 | sort -u || true)"
  fi

  if [[ -n "$pids" ]]; then
    echo "[STOP] A libertar porta $port (PIDs: $pids)..."
    for p in $pids; do
      kill "$p" 2>/dev/null || true
    done
    sleep 1
    for p in $pids; do
      kill -9 "$p" 2>/dev/null || true
    done
  fi
  echo "[OK] $name parado (porta $port livre)."
}

if [[ "$TARGET" == "all" ]]; then
  for svc in smart-gateway smart-payments smart-credit smart-auth smart-discovery; do
    stop_one "$svc"
  done
else
  stop_one "$TARGET"
fi
