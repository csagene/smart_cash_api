#!/usr/bin/env bash
set -euo pipefail

BASE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$BASE_DIR/docker"

docker compose --env-file ../config/.env.172.31.4.58 -f docker-compose.prod.yml up -d --build
docker compose --env-file ../config/.env.172.31.4.58 -f docker-compose.prod.yml ps
