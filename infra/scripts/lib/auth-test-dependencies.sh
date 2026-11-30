#!/usr/bin/env bash
# Sourced by disposable live/load runners only. Never read production env files.
start_auth_test_dependencies() {
  local auth_container="$1"
  export LOFT_TEST_REDIS_PASSWORD
  export LOFT_TEST_REDIS_PORT
  export LOFT_TEST_JWT_SECRET_B64
  LOFT_TEST_REDIS_PASSWORD="$(openssl rand -hex 32)"
  LOFT_TEST_JWT_SECRET_B64="$(openssl rand -base64 32)"
  docker run -d --rm --name "$auth_container" \
    -e LOFT_TEST_REDIS_PASSWORD -p 127.0.0.1::6379 \
    redis:7.4.12-alpine3.22@sha256:52d1ea8a654b10f06af3ecda4e9dbcd035c7868b5c49ee7975de917f81de13db \
    sh -ec 'umask 077; printf "requirepass %s\n" "$LOFT_TEST_REDIS_PASSWORD" > /tmp/auth-test.conf; exec redis-server /tmp/auth-test.conf --maxmemory 128mb --maxmemory-policy noeviction --appendonly no --save ""' >/dev/null
  for _ in $(seq 1 60); do
    if docker exec "$auth_container" sh -ec 'REDISCLI_AUTH="$LOFT_TEST_REDIS_PASSWORD" redis-cli ping' 2>/dev/null | grep -qx PONG; then
      LOFT_TEST_REDIS_PORT="$(docker port "$auth_container" 6379/tcp | head -n 1 | sed 's/.*://')"
      return
    fi
    sleep 1
  done
  echo 'Disposable auth Redis did not start' >&2
  return 1
}
