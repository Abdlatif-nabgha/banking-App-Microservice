#!/usr/bin/env bash

# Stops the processes started by scripts/start-local-services.sh.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PID_DIR="$ROOT_DIR/.local/pids"

[[ -d "$PID_DIR" ]] || { echo "No tracked local services found."; exit 0; }

for pid_file in "$PID_DIR"/*.pid; do
  [[ -e "$pid_file" ]] || continue
  service="$(basename "$pid_file" .pid)"
  pid="$(<"$pid_file")"

  if kill -0 "$pid" 2>/dev/null; then
    echo "Stopping $service (PID $pid)..."
    kill "$pid"
  else
    echo "$service is no longer running."
  fi
  rm -f "$pid_file"
done
