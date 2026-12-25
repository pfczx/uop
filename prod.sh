#!/usr/bin/env bash
set -e

echo "============================================================"
echo "  UOP PROD ENVIRONMENT"
echo "============================================================"

docker compose -f docker-compose.yml up -d

echo ""
echo "Prod containers started (postgres + backend)."
echo "App: http://localhost:8081"
echo "Actuator: http://localhost:8081/actuator/health (prod profile; no dev endpoints, no /ui frontend)"
