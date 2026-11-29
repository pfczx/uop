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

export POSTGRES_DB="${POSTGRES_DB:-uop}"
export POSTGRES_USER="${POSTGRES_USER:-postgres}"
export POSTGRES_PASSWORD="${POSTGRES_PASSWORD:-postgres}"
export POSTGRES_PORT="${POSTGRES_PORT:-5433}"

echo "[1/5] Killing old Spring/Java processes..."
pkill -f "spring-boot:run" 2>/dev/null || true
pkill -f "java.*uop-backend" 2>/dev/null || true
pkill -f "uop-agent-.*\.jar" 2>/dev/null || true
sleep 2

echo "[2/5] Freeing ports 8080/8081/9090..."
fuser -k 8080/tcp 2>/dev/null || true
fuser -k 8081/tcp 2>/dev/null || true
fuser -k 9090/tcp 2>/dev/null || true
sleep 1

echo "[3/5] Starting Docker Postgres (detached)..."
docker compose -f docker-compose.dev.yml down -v 2>/dev/null || true
docker compose -f docker-compose.dev.yml up -d

echo "[4/5] Waiting for Postgres to be healthy..."
for i in $(seq 1 30); do
  if docker compose -f docker-compose.dev.yml exec -T postgres pg_isready -U "${POSTGRES_USER}" -d "${POSTGRES_DB}" >/dev/null 2>&1; then
    echo "    Postgres is ready."
    break
  fi
  echo "    waiting... ($i/30)"
  sleep 2
done

echo "[5/5] Building backend + agent..."
./mvnw -q -pl uop-backend -am compile -DskipTests
./mvnw -q -pl uop-agent -am package -DskipTests

# Locate the freshly built agent fat jar (skip the shaded "original-*.jar").
AGENT_JAR=""
for f in uop-agent/target/uop-agent-*.jar; do
  [ -f "$f" ] || continue
  case "$f" in *original*) continue ;; esac
  AGENT_JAR="$(pwd)/$f"
done

if [ -z "$AGENT_JAR" ]; then
  echo "    WARNING: agent jar not found, the Start Agent button will not work."
else
  echo "    Agent jar: $AGENT_JAR"
fi

echo ""
echo "============================================================"
echo "  Starting Spring Boot with dev profile..."
echo "  Dev endpoints:"
echo "    App:           http://localhost:8080"
echo "    Playground:    http://localhost:8080/playground.html"
echo "    Dev API:       http://localhost:8080/api/dev"
echo "    Actuator:      http://localhost:8081/actuator/health"
echo "============================================================"
echo ""

JVM_ARGS="-Dfile.encoding=UTF-8"
if [ -n "$AGENT_JAR" ]; then
  JVM_ARGS="$JVM_ARGS -Dapp.dev.agent-jar=$AGENT_JAR"
fi

if [ "${AUTO_START_AGENT:-0}" = "1" ]; then
  echo "AUTO_START_AGENT=1 -> starting backend in background and launching a demo agent..."
  ./mvnw -pl uop-backend spring-boot:run \
    -Dspring-boot.run.profiles=dev \
    -Dspring-boot.run.jvmArguments="$JVM_ARGS" &
  APP_PID=$!

  cleanup() {
    kill "$APP_PID" 2>/dev/null || true
    pkill -f "java.*uop-backend" 2>/dev/null || true
    pkill -f "uop-agent-.*\.jar" 2>/dev/null || true
  }
  trap cleanup INT TERM EXIT

  echo "    waiting for the app to become ready..."
  for i in $(seq 1 60); do
    if curl -sf http://localhost:8080/api/dev/ping >/dev/null 2>&1; then
      echo "    App is ready."
      break
    fi
    sleep 2
  done

  echo "    starting demo agent via /api/dev/agents/start ..."
  curl -s -X POST http://localhost:8080/api/dev/agents/start || true
  echo ""

  wait "$APP_PID"
else
  echo "Open http://localhost:8080/playground.html and press 'Start Agent'."
  echo ""
  ./mvnw -pl uop-backend spring-boot:run \
    -Dspring-boot.run.profiles=dev \
    -Dspring-boot.run.jvmArguments="$JVM_ARGS"
fi