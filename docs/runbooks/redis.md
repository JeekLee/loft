# Redis operations

Redis is infrastructure only in ADR-0048; authentication still uses Spring Session JDBC.

Before deploy, generate an independent password with `openssl rand -hex 32` and put it in the main checkout's
`infra/.env.prod` as `LOFT_REDIS_PASSWORD` through the normal secret workflow. Never log it.
The value must be nonempty hex (64 hex characters recommended). Deploy checks presence, and Redis validates hex.
Do not reuse credentials from the predecessor project, the database, Google, or LiveKit. Check VM free memory for the new 256 MiB container
budget before deployment; do not enlarge it without reviewing the predecessor project's budget. This work never changes the predecessor project.

Production connects with `LOFT_REDIS_HOST=redis`, `LOFT_REDIS_PORT=6379`, `LOFT_REDIS_PASSWORD`;
optional `LOFT_REDIS_CONNECT_TIMEOUT` and `LOFT_REDIS_COMMAND_TIMEOUT` default to 2s.
Local dev: copy the example env, start `pnpm dev:infra`, then `pnpm dev:server`.
Redis binds only `127.0.0.1:16379`, uses the example hex password, and has the same noeviction/persistence limits.
E2E server harnesses explicitly set loopback/port 1/unused password while no auth adapter consumes Redis;
they do not inherit production Redis endpoints. Hermetic environment filtering strips all LOFT_REDIS_*.

Observe the private `/actuator/health/redis` group; UP is 200, DOWN is 503, status only.
Until JWT cutover, Redis is excluded from primary aggregate membership by `RedisHealthConfig`.
With other dependencies healthy, aggregate health remains HTTP 200
`{"status":"UP","groups":["liveness","readiness","redis","storage"]}` even when Redis is down;
application smoke does not report a false JDBC-session outage. Other dependency failures still affect aggregate health.
Compose Redis healthchecks and explicit deploy/rollback Redis waits remain required.
Liveness remains 200 UP and is the container healthcheck. Readiness state remains independent.
Do not change container liveness to the aggregate endpoint.

Redis service health uses authenticated PING. Inspect through `docker compose ... exec redis` with
`REDISCLI_AUTH="$LOFT_REDIS_PASSWORD"` inside the container environment, never `redis-cli -a`.
Monitor used_memory/maxmemory, RSS, rejected writes/OOM and evicted_keys (must stay zero).
Do not fix capacity by changing eviction policy. Future auth admission controls and actual record sizing
must be validated when auth adapters are added.

Restart destroys future auth state; persistence, backups, and reusable data volumes are intentionally absent.
Recover service availability then ask affected users to log in again after auth cutover.
Deploy and rollback both pull/start/wait for Redis, while old rollback server images simply ignore it.
Do not stop or alter `predecessor-prod-redis-1`, expose a host port in production, or attach its network/volume.

Existing full-app integration fixtures disable Redis health and substitute readinessState in that test-only group; the opt-in RedisHealthIT exercises the real dependency. Live/load harness startup waits use liveness while their explicit unused Redis endpoint stays isolated.
