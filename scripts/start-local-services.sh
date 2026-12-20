#!/usr/bin/env bash

# Starts the Banking application locally in dependency order.
# Logs: .local/logs/<service>.log
# PIDs: .local/pids/<service>.pid

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="$ROOT_DIR/.local/logs"
PID_DIR="$ROOT_DIR/.local/pids"
START_TIMEOUT_SECONDS="${START_TIMEOUT_SECONDS:-120}"

SERVICES=(
  "config-service:9999"
  "discovery-service:8761"
  "customer-service:8080"
  "account-service:8081"
  "transaction-service:8082"
  "chatboot-service:8083"
  "notification-service:8084"
  "gateway-service:8888"
)

command -v curl >/dev/null || { echo "curl is required." >&2; exit 1; }
command -v mvn >/dev/null || { echo "Maven (mvn) is required." >&2; exit 1; }

mkdir -p "$LOG_DIR" "$PID_DIR"

is_healthy() {
  local port="$1"
  curl --fail --silent --max-time 2 "http://localhost:${port}/actuator/health" \
    | grep -q '"status":"UP"'
}

wait_for_health() {
  local service="$1"
  local port="$2"
  local elapsed=0

  printf 'Waiting for %s on port %s' "$service" "$port"
  until is_healthy "$port"; do
    if (( elapsed >= START_TIMEOUT_SECONDS )); then
      printf '\n%s did not become healthy within %s seconds.\n' "$service" "$START_TIMEOUT_SECONDS" >&2
      printf 'See %s\n' "$LOG_DIR/$service.log" >&2
      return 1
    fi
    printf '.'
    sleep 2
    ((elapsed += 2))
  done
  printf ' ready\n'
}

start_service() {
  local service="$1"
  local port="$2"
  local pid_file="$PID_DIR/$service.pid"

  if is_healthy "$port"; then
    echo "$service is already healthy on port $port; skipping."
    return
  fi

  if [[ -f "$pid_file" ]] && kill -0 "$(<"$pid_file")" 2>/dev/null; then
    echo "$service already has a tracked process but is not healthy. See $LOG_DIR/$service.log" >&2
    return 1
  fi

  echo "Starting $service..."
  (
    cd "$ROOT_DIR"
    exec mvn -pl "$service" spring-boot:run
  ) >"$LOG_DIR/$service.log" 2>&1 &
  echo $! >"$pid_file"

  wait_for_health "$service" "$port"
}

for entry in "${SERVICES[@]}"; do
  IFS=: read -r service port <<<"$entry"
  start_service "$service" "$port"
done

echo
echo "All services are healthy. Gateway: http://localhost:8888/swagger-ui.html"
