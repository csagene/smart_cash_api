#!/usr/bin/env bash
set -euo pipefail

# Uso:
#   ./scripts/logs.sh all             # Logs em tempo real de TODOS os microsserviços
#   ./scripts/logs.sh smart-auth      # Logs em tempo real apenas do smart-auth
#   ./scripts/logs.sh smart-credit    # Logs em tempo real apenas do smart-credit

BASE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="$BASE_DIR/logs"
TARGET="${1:-all}"

mkdir -p "$LOG_DIR"

if [[ "$TARGET" == "all" ]]; then
  echo "=== A acompanhar logs em tempo real de TODOS os microsserviços (Ctrl+C para sair) ==="
  touch "$LOG_DIR/smart-discovery.log" "$LOG_DIR/smart-auth.log" "$LOG_DIR/smart-credit.log" "$LOG_DIR/smart-payments.log" "$LOG_DIR/smart-gateway.log"
  exec tail -n 40 -f "$LOG_DIR"/*.log
else
  log_file="$LOG_DIR/${TARGET}.log"
  touch "$log_file"
  echo "=== A acompanhar logs em tempo real de $TARGET (Ctrl+C para sair) ==="
  exec tail -n 100 -f "$log_file"
fi
