#!/usr/bin/env bash
set -e

echo "============================================================"
echo "  UOP DEV ENVIRONMENT"
echo "============================================================"

# Load .env if present
if [ -f .env ]; then
  set -a
  . .env
  set +a
fi

docker compose -f docker-compose.dev.yml up -d --build

echo ""
echo "Dev containers started (postgres + backend in dev mode)."
echo "App: http://localhost:8080"
echo "Playground: http://localhost:8080/playground.html"
echo "Dev API: http://localhost:8080/api/dev"
echo "Lightweight frontend: http://localhost:8080/ui"
