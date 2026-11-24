# ADR-0037: infra layout by technical role

## Status

Accepted — 2026-11-24. PR A implements layout only; QueryDSL and JdbcTemplate removal are PR B.

## Context

BC infrastructure mixed counterpart BCs (`identity`, `studio`), technologies (`persistence`, `storage`, `mp3`)
and features (`member`, `retention`, `announcement`). Equivalent adapters and account deletion listeners
therefore lived in different places. The flat persistence bucket also hid entities, read models and repository adapters.
The reference is Connectors `dev`, `account/account-infra`, adapted to Loft's existing events and scheduled work.

## Decision

Every `contexts/<bc>/<bc>-infra` uses technical roles beneath `com.jeeklee.loft.<bc>.infrastructure`:

| Package below `<bc>.infrastructure` | Role / names |
|---|---|
| `config` | Spring configuration, `*Config`, `*Properties`; per-BC `*JpaConfig` |
| `entity` | JPA entities and keys: `*JpaEntity`, `*JpaKey` |
| `mapper` | Domain/entity conversion: `*EntityMapper` |
| `repository` | Application repository adapters: `*RepositoryImpl`; persistence helpers |
| `repository.jpa` | Spring Data interfaces: `Jpa*Repository` |
| `repository.jpa.custom`, `.impl` | Custom fragments (reserved for PR B) |
| `dao` | Application read-model adapters: `*DaoImpl` |
| `external.<target>` | Other BCs or systems: identity, playback, storage, mp3, crypto, random, map, avatar, context, etc. |
| `listener` | Spring event consumers, account deletion and lifecycle reactions |
| `scheduler` | Scheduled jobs, sweeps and scheduling adapters |
| `exception` | Infrastructure exceptions |

Planner calls: `listener` and `scheduler` are separate top-level packages because Loft has many of both;
`external.<target>` covers both other BCs and outside systems, so storage adapters use `external.storage`.
A listener that also adapts a port follows its main event-consumer role, without splitting behavior.
Existing listener names (`*Source`, `*Relay`, `*Lifecycle`, `*Cleanup`) stay unchanged; placement is enforced by annotation.
`ExecutorPlaybackScheduler` and `StudioChannelSweeper` live in `scheduler` as scheduling adapters;
`PerformAlertBootSweep` is a startup sweep there. `OccupancyRelay` subscribes to a BC-owned feed rather than a
Spring event and remains `external.world`. `WorldStudioSigns` remains `external.world` as a world port adapter.
`Constraints` is a repository helper; `SnapshotReportContextSource` uses `external.context`;
Tiled map loading uses `external.map` and the avatar manifest uses `external.avatar`.

Each JPA BC declares `config.<Bc>JpaConfig`, with `@EntityScan` scanning exactly its own `entity` package
and `@EnableJpaRepositories` scanning exactly its own `repository.jpa` package. Component scanning still starts
at `com.jeeklee.loft`. Every destination package carries `@NullMarked` in package-info.java.

ArchUnit `INFRASTRUCTURE_LAYOUT` checks the top-level allow-list, entity/key/mapper/repository/DAO naming locations,
configuration and properties placement, Spring event method placement and `@Scheduled` placement.
`JPA_CONFIG_PER_BC` checks the separate config/entity/repository packages and scan targets.
Existing Gradle module boundaries remain in force; API modules still see infra only through runtime dependencies.

## Consequences

Class names and behavior are unchanged. The planner approved the minimum public visibility needed when
formerly package-private entities, constructors/accessors, mappers and Spring Data interfaces cross package boundaries.
These visibility modifiers, JPA scan updates, imports/packages and package nullness defaults are the production changes.
There are no class renames. No SQL, transactions, locks, event timing, schema, HTTP or protobuf changes are included.
JdbcTemplate adapters move to `repository`/`dao` unchanged. QueryDSL dependencies, generated types, entities for
JDBC-only tables and the JDBC ban are deferred to PR B, as is the QueryDSL layer rule.

The complete move manifest is [infra layout moves](0037-infra-layout-moves.md).
