# ADR-0048: Redis for auth state

## Status

Accepted — 2026-11-25. Infrastructure only; Spring Session JDBC authentication remains unchanged.

## Decision

Add `:shared:setting:redis` for Spring Data Redis / Lettuce connection configuration, bounded connect/command
timeouts and password-redacted `loft.redis.*` properties. Use Spring Boot Redis health. No Redisson, auth adapters,
refresh records, JWTs, PKCE, or session migrations are introduced here. BC domain/app/API cannot depend on Redis.
Only BC infrastructure and runnable/server may consume the module; the module itself may depend only on kernel.

Production uses official `redis:7.4.12-alpine3.22`, pinned to the linux/arm64/v8 manifest
`sha256:52d1ea8a654b10f06af3ecda4e9dbcd035c7868b5c49ee7975de917f81de13db`.
Verified using `docker buildx imagetools inspect redis:7.4.12-alpine3.22` on 2026-11-25.
Development uses the same exact patch tag with platform selection for developer machines.

Redis lives only on the Compose default network (`loft_default` in production). No published production ports,
external networks, fixed container names, shared volumes, or endpoints belonging to the predecessor project. The existing
`predecessor-prod-redis-1` remains entirely separate. An independent hex password is required and written with umask
077 into a redis-owned temporary config, never a Redis process argument. Environment values remain visible
to Docker administrators, as with existing deployment secrets.

Set `maxmemory 128mb`, `maxmemory-policy noeviction`, container memory 256 MiB, and CPU 0.25.
Auth state is not disposable cache: silently evicting live refresh/OAuth records is unacceptable.
Future auth adapters must turn OOM/dependency failures into explicit failed operations, with memory/admission
monitoring. The initial budget includes allocator, client and command-buffer headroom; the coordinator must
check shared VM memory before deployment. Generation-based refresh families in the approved design use O(1)
storage, rather than a growing tombstone list; actual auth-record sizing belongs to that adapter PR.

Persistence is none: `appendonly no`, `save ""`, no data volume. Redis restart loses auth state and will require
login again after the later auth cutover, which the user accepted. No stale refresh/revocation backup can be
restored. An app-only redeploy need not recreate Redis. Existing PostgreSQL backups are unchanged.
The image-declared /data volume is overridden with tmpfs, preventing an anonymous disk volume.
Compose defines no Redis data volume.

## Health and deployment

Spring connects lazily: startup and unit tests need no Redis. Spring Redis repository scanning is disabled;
there are no Redis repositories or application Redis reads/writes yet. The health indicator is the only consumer.

With PostgreSQL/storage healthy, Redis up gives HTTP 200 at aggregate `/actuator/health`:
`{"status":"UP","groups":["liveness","readiness","redis","storage"]}`.
Redis down leaves the same HTTP 200 UP aggregate response: current JDBC sessions do not depend on Redis.
`RedisHealthConfig` uses Boot’s HealthEndpointGroupsPostProcessor to exclude only the Redis contributor
from primary-group membership, preserving all other health contributors and named groups. Revisit this
exclusion at JWT cutover when authentication actually depends on Redis.
Private `/actuator/health/redis` returns HTTP 200 `{"status":"UP"}` or HTTP 503
`{"status":"DOWN"}`. Details/components stay hidden. Liveness contains only `livenessState` and
continues HTTP 200 `{"status":"UP"}`; the standard readiness group contains only `readinessState`.
Use the private Redis group to observe the dependency; nginx does not expose group routes.

The server Docker healthcheck targets liveness, so Redis failure never marks server liveness unhealthy or
causes a restart loop. Docker restart policies also do not restart containers merely for unhealthy status.
Deploy still requires Redis healthy via depends_on and explicit waits. Existing smoke checks aggregate
health and does not report a functioning JDBC application down solely because Redis is unavailable.
Rollback retains compose/env/Redis; old images ignore the new Redis variables.
The same pull/up/Redis wait functions run for normal deploy and rollback.

## Consequences

One additional isolated infrastructure process, with a 256 MiB hard limit, is required at deploy time.
See [Redis runbook](../runbooks/redis.md) for prerequisites and failure handling. Future JWT access lifetime
is 15 minutes and refresh families have a 30-day absolute lifetime; this PR implements neither.

Existing full-app integration fixtures disable Redis health and substitute readinessState in that test-only group; the opt-in RedisHealthIT exercises the real dependency. Live/load harness startup waits use liveness while their explicit unused Redis endpoint stays isolated.
