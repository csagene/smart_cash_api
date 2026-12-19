#!/usr/bin/env bash
set -euo pipefail

# Uso:
#   ./scripts/start.sh all                  # Sobe todos na ordem correcta (limpando portas antes)
#   ./scripts/start.sh all -f               # Sobe todos e abre logs em tempo real
#   ./scripts/start.sh smart-auth           # Sobe apenas 1 serviço (limpando a porta 8081 antes)
#   ./scripts/start.sh smart-auth -f        # Sobe apenas smart-auth e acompanha logs em tempo real

BASE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$BASE_DIR/config/.env.172.31.4.58"
LOG_DIR="$BASE_DIR/logs"
RUN_DIR="$BASE_DIR/run"

mkdir -p "$LOG_DIR" "$RUN_DIR"

if [[ -f "$ENV_FILE" ]]; then
  set -a
  source "$ENV_FILE"
  set +a
fi

# Configurar JAVA_HOME / Java 21 automaticamente
if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
  export JAVA_HOME
  export PATH="${JAVA_HOME}/bin:${PATH}"
else
  for candidate in /opt/jdk/*21* /usr/lib/jvm/*21* /usr/java/*21* /opt/*jdk*21* /opt/*java*21*; do
    if [[ -x "${candidate}/bin/java" ]]; then
      export JAVA_HOME="$candidate"
      export PATH="${JAVA_HOME}/bin:${PATH}"
      break
    fi
  done
fi

JAVA_BIN="${JAVA_HOME:+${JAVA_HOME}/bin/}java"
if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
  JAVA_BIN="java"
fi

echo "[JAVA] Binário: $(command -v "$JAVA_BIN")"
"$JAVA_BIN" -version 2>&1 | head -n 1 || true

TARGET="${1:-all}"
FOLLOW="${2:-}"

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

kill_port_and_pid() {
  local name="$1"
  local port="$2"
  local pid_file="$RUN_DIR/${name}.pid"

  if [[ -f "$pid_file" ]]; then
    local old_pid
    old_pid="$(cat "$pid_file" 2>/dev/null || true)"
    if [[ -n "$old_pid" ]] && kill -0 "$old_pid" 2>/dev/null; then
      echo "[CLEAN] A parar instância anterior de $name (PID $old_pid)..."
      kill "$old_pid" 2>/dev/null || true
      sleep 1
      kill -9 "$old_pid" 2>/dev/null || true
    fi
    rm -f "$pid_file"
  fi

  # Mata qualquer outro processo que esteja a ocupar a porta
  local pids=""
  if command -v lsof >/dev/null 2>&1; then
    pids="$(lsof -ti tcp:"$port" 2>/dev/null || true)"
  elif command -v fuser >/dev/null 2>&1; then
    pids="$(fuser "${port}/tcp" 2>/dev/null || true)"
  elif command -v ss >/dev/null 2>&1; then
    pids="$(ss -tulpn 2>/dev/null | grep -E ":${port}\b" | grep -oE 'pid=[0-9]+' | cut -d= -f2 | sort -u || true)"
  fi

  if [[ -n "$pids" ]]; then
    echo "[CLEAN] Porta $port ocupada (PIDs: $pids). A terminar processos..."
    for p in $pids; do
      kill "$p" 2>/dev/null || true
    done
    sleep 1
    for p in $pids; do
      kill -9 "$p" 2>/dev/null || true
    done
    sleep 1
  fi
}

start_one() {
  local name="$1"
  local port
  port="$(get_port "$name")"
  if [[ -z "$port" ]]; then
    echo "[ERRO] Serviço desconhecido: $name"
    echo "Serviços válidos: smart-discovery | smart-auth | smart-credit | smart-payments | smart-gateway | all"
    exit 1
  fi

  local jar="$BASE_DIR/jars/${name}.jar"
  local cfg="$BASE_DIR/config/${name}.yml"
  local pid_file="$RUN_DIR/${name}.pid"
  local log_file="$LOG_DIR/${name}.log"

  if [[ ! -f "$jar" ]]; then
    echo "[ERRO] JAR não encontrado: $jar"
    exit 1
  fi
  if [[ ! -f "$cfg" ]]; then
    echo "[ERRO] Ficheiro de configuração externo não encontrado: $cfg"
    exit 1
  fi

  kill_port_and_pid "$name" "$port"

  echo "[START] A iniciar $name na porta $port (config externa: config/${name}.yml)..."
  nohup "$JAVA_BIN" -Xms128m -Xmx512m \
    -jar "$jar" \
    --spring.config.additional-location="file:${cfg}" \
    > "$log_file" 2>&1 &
  echo $! > "$pid_file"
}

wait_for_port() {
  local name="$1"
  local port
  port="$(get_port "$name")"
  local pid_file="$RUN_DIR/${name}.pid"
  local log_file="$LOG_DIR/${name}.log"
  local pid
  pid="$(cat "$pid_file" 2>/dev/null || true)"

  echo -n "  A aguardar $name na porta $port"
  for _ in $(seq 1 45); do
    if curl -sf "http://127.0.0.1:${port}/actuator/health" >/dev/null 2>&1; then
      echo " [UP]"
      return 0
    fi
    if [[ -n "$pid" ]] && ! kill -0 "$pid" 2>/dev/null; then
      echo " [FALHOU!]"
      echo "  --- Últimas linhas de logs/${name}.log ---"
      tail -n 20 "$log_file" 2>/dev/null || true
      echo "  -----------------------------------------"
      return 1
    fi
    echo -n "."
    sleep 2
  done
  echo " [TIMEOUT — consulte ./scripts/logs.sh $name]"
}

if [[ "$TARGET" == "all" ]]; then
  start_one "smart-discovery"
  wait_for_port "smart-discovery"

  start_one "smart-auth"
  start_one "smart-credit"
  start_one "smart-payments"
  wait_for_port "smart-auth"
  wait_for_port "smart-credit"
  wait_for_port "smart-payments"

  start_one "smart-gateway"
  wait_for_port "smart-gateway"

  echo ""
  echo "=================================================================="
  echo " Banco Smart API activa em http://${SERVER_HOST:-172.31.4.58}:${GATEWAY_PORT:-8080}"
  echo " Eureka Dashboard : http://${SERVER_HOST:-172.31.4.58}:${EUREKA_PORT:-8761}"
  echo " Swagger Auth     : http://${SERVER_HOST:-172.31.4.58}:${AUTH_PORT:-8081}/swagger-ui.html"
  echo " Swagger Credit   : http://${SERVER_HOST:-172.31.4.58}:${CREDIT_PORT:-8082}/swagger-ui.html"
  echo " Swagger Payments : http://${SERVER_HOST:-172.31.4.58}:${PAYMENTS_PORT:-8083}/swagger-ui.html"
  echo " Ver logs ao vivo : ./scripts/logs.sh all"
  echo "=================================================================="
else
  start_one "$TARGET"
  if [[ "$FOLLOW" != "-f" && "$FOLLOW" != "--logs" && "$FOLLOW" != "--follow" ]]; then
    wait_for_port "$TARGET"
  fi
fi

if [[ "$FOLLOW" == "-f" || "$FOLLOW" == "--logs" || "$FOLLOW" == "--follow" ]]; then
  exec "$BASE_DIR/scripts/logs.sh" "$TARGET"
fi
