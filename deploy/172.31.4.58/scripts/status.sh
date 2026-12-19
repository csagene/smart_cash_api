#!/usr/bin/env bash
set -u

BASE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUN_DIR="$BASE_DIR/run"

check_service() {
  local name="$1"
  local port="$2"
  local pid="-"
  if [[ -f "$RUN_DIR/${name}.pid" ]]; then
    pid="$(cat "$RUN_DIR/${name}.pid" 2>/dev/null || echo "-")"
  fi
  local code
  code=$(curl -s -o /dev/null -w "%{http_code}" --max-time 3 "http://127.0.0.1:${port}/actuator/health" || echo "000")
  if [[ "$code" == "200" ]]; then
    printf "  [UP]   %-16s | PID %-7s | http://172.31.4.58:%s/actuator/health\n" "$name" "$pid" "$port"
  else
    printf "  [DOWN] %-16s | PID %-7s | porta %s (HTTP %s)\n" "$name" "$pid" "$port" "$code"
  fi
}

echo "=== Estado dos Microsserviços Banco Smart (172.31.4.58) ==="
check_service "smart-discovery" "8761"
check_service "smart-gateway"   "8080"
check_service "smart-auth"      "8081"
check_service "smart-credit"    "8082"
check_service "smart-payments"  "8083"
