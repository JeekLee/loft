# ADR-0043: shared layout: setting vs support

## Status

Accepted — 2026-11-25. Layout only; supersedes module/package placement in ADR-0011, ADR-0035 and ADR-0038.

## Context

[Connectors dev](https://github.com/JeekLee/Connectors/tree/dev) places technology setup modules beside one another
under `setting/{database,redis,search,storage,...}` and cross-cutting features under
`support/{cache,concurrency,security,swagger}`. Its concurrency module owns `@GlobalLock` and its aspect.
Loft's storage module had been outside setting while the advisory-lock implementation lived inside database setup.

## Decision

| Gradle module | Directory | Java package | Responsibility |
|---|---|---|---|
| `:shared:kernel` | `shared/kernel` | `com.jeeklee.loft.shared` | Unchanged primitives, including `lock.AdvisoryLock` and `LockNamespace` |
| `:shared:protocol` | `shared/protocol` | `com.jeeklee.loft.protocol.v1` | Unchanged generated protocol |
| `:shared:setting:database` | `shared/setting/database` | `com.jeeklee.loft.shared.setting.database` | JPA/Flyway setup and all existing migrations |
| `:shared:setting:redis` | `shared/setting/redis` | `com.jeeklee.loft.shared.setting.redis` | Lettuce connection, properties, Spring Redis health (ADR-0048) |
| `:shared:setting:storage` | `shared/setting/storage` | `com.jeeklee.loft.shared.setting.storage` | Former `shared/storage`; object storage and object lifecycle |
| `:shared:support:security` | `shared/support/security` | `com.jeeklee.loft.shared.support.security` | Caller/authority annotations, SPI, CSRF and security error handlers (ADR-0047) |
| `:shared:support:concurrency` | `shared/support/concurrency` | `com.jeeklee.loft.shared.support.concurrency` | `AdvisoryLockAspect`, `PgAdvisoryLocks`, `AdvisoryLockConfiguration` |

Storage uses technical roles following ADR-0037 where applicable. Classes retain their names.

| Package below `shared.setting.storage` | Classes / role |
|---|---|
| root | `ObjectStore`, `ObjectStoreException`, `ReadUrl`, `ObjectWriteJournal`, `ObjectRemovalQueue`, `StoredObjectReferences`, `ObjectRemovals`, `ImageObjects`: shared contracts and object lifecycle orchestration |
| `config` | `StorageConfig`, `StorageProperties`, `OciClientSettings`, `StorageBeanDependencies`: bean wiring, properties and client budgets |
| `local` | `LocalObjectStore`, `LocalObject`, `SignedLocalObjects`: local disk and signed reads |
| `oci` | `OciObjectStore`, `OciStorageClient`, `SdkOciStorageClient`, `BoundedInstancePrincipalBuilder`: OCI integration and bounded authentication |
| `repository` | `ObjectWriteJournalImpl`, `ObjectRemovalQueueImpl`: existing journal/removal persistence |
| `scheduler` | `ObjectRemovalSweeper`, `OciParCleanup`: lifecycle sweeps |
| `controller` | `LocalStorageController`: existing hidden local media endpoint |

Every destination package carries `@NullMarked`, enforced by `PACKAGES_ARE_NULL_MARKED` ([ADR-0050](0050-null-marked-packages.md)). Former package peers receive only the public visibility needed
across these package boundaries; no method bodies or nullability decisions change.

`setting:*` may depend on kernel and other `setting:*`; `support:*` may depend on kernel and `setting:*`.
Neither may depend on BC modules, runnable, protocol or support modules. Kernel/protocol rules remain unchanged.
BC infra may consume setting/support modules; domain/app may not. ADR-0047 adds the narrow exception that BC API modules may consume support/security for caller and authority annotations. The composition root consumes the
storage and concurrency modules explicitly. Gradle `loft.module-boundaries` enforces module edges; ArchUnit
checks technical shared callers, independence, kernel exclusions, package/module placement and advisory SQL ownership.

Actual edges remain minimal: storage → database/kernel; concurrency → database/kernel;
studio-infra and social-infra → concurrency (programmatic locks); runnable/server → concurrency (aspect wiring).
Track-infra, studio-infra and runnable/server replace their old storage dependency with setting/storage.
The AOP dependency and advisory-lock integration tests move from database to concurrency.

## Consequences

Component scanning still starts at `com.jeeklee.loft`; the moved components and imports keep their beans.
`loft.storage.*`, `loft.upload.removal-sweep-interval`, signed local URLs, HTTP/OpenAPI, SQL, transaction boundaries,
lock order and namespaces remain unchanged. No migrations are added or edited; database keeps all migration resources.
Tests follow their implementation modules. The server Dockerfile copies all of `apps/server` and builds
`:runnable:server:bootJar`; its jar path and deploy commands do not depend on either moved module directory.
Historical plans retain their original paths; this ADR and the maintained architecture documents describe current placement.

The full dev-context bean comparison is 972 → 972 definitions, with no additions/removals/type changes after
canonicalizing moved FQNs and generated proxy suffixes. Boot derives the properties bean ID from its type:
`loft.storage-com.jeeklee.loft.shared.storage.StorageProperties` becomes
`loft.storage-com.jeeklee.loft.shared.setting.storage.config.StorageProperties`. No source references the old ID;
this generated implementation name is not a contract (coordinator-approved). Explicit bean names and property keys stay unchanged.

ADR-0048 adds Redis with a narrower rule: Redis setup may depend only on kernel; only BC infra and runnable/server may depend on Redis setup. Other setting/support modules may not consume it.


## Realtime transport exception (ADR-0052)

`:shared:support:realtime` (`shared/support/realtime`, package `shared.support.realtime`)
owns `/ws` transport, origin checks, authentication hooks, connection registry, serialized sends,
bounded FIFO/baseline recovery, sweep, frame budgets, throttling and protobuf envelope routing.
It may depend on `:shared:protocol` (the Java generation of `packages/protocol`) in addition to
kernel/setting. This is an explicit exception to the support → protocol prohibition: the single
envelope is the transport contract, not a BC implementation. No BC or runnable dependency is allowed.
BC API and infra modules and runnable may consume realtime; domain/app remain excluded.
Authentication and world/playback policy adapters stay in runnable until their respective BC PRs.
BC APIs no longer assemble their own infra at runtime: runnable declares all ten infra
`runtimeOnly` dependencies. No existing API test needs infra, so those edges are removed from every configuration.
The union of project dependencies across every configuration must be acyclic; only the
automatic self test-fixture edges are excluded. `verifyProjectDependencyCycles` runs with `check`.
