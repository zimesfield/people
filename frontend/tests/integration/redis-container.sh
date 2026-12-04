#!/usr/bin/env sh
set -eu

container=$(docker run --rm --detach --publish 127.0.0.1::6379 redis:7.4-alpine@sha256:7f7d30b7fdd09467bac58198a1f166dd69789d348d4fe859cccb20e0cf287fbe)
trap 'docker stop "$container" >/dev/null' EXIT
port=$(docker port "$container" 6379/tcp)
attempt=0
until docker exec "$container" redis-cli ping | grep -q PONG; do
  attempt=$((attempt + 1))
  if [ "$attempt" -ge 30 ]; then exit 1; fi
  sleep 1
done
PEOPLE_TEST_REDIS_CONTAINER="$container" PEOPLE_TEST_REDIS_URL="redis://$port" pnpm exec vitest run tests/integration
