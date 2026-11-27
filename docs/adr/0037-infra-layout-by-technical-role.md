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
| `runtime` | In-memory actor hosting and execution/lifecycle resources |
| `lifecycle` | Startup bootstrap and readiness barriers |
| `metrics` | App metric-port implementations and registration |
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
at `com.jeeklee.loft`. Every destination package carries `@NullMarked` in package-info.java, enforced by `PACKAGES_ARE_NULL_MARKED` ([ADR-0050](0050-null-marked-packages.md)).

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


## PR B addendum: QueryDSL and JDBC adapter removal (2026-11-24)

Use the maintained OpenFeign QueryDSL fork, pinned to **7.7** in the version catalog.
[Maven Central metadata](https://repo.maven.apache.org/maven2/io/github/openfeign/querydsl/querydsl-jpa/maven-metadata.xml)
identifies 7.7 as the latest stable; the [release artifacts](https://repo.maven.apache.org/maven2/io/github/openfeign/querydsl/querydsl-jpa/7.7/)
were published on 2026-09-23, over two weeks before this decision. In 7.7 `querydsl-jpa` is Jakarta by default
and has no `jakarta` classifier; `querydsl-apt` retains that classifier. The planner approved these coordinates.
The `loft.infra` convention alone configures annotation processing, with Jakarta persistence on the processor path.
Generated Q classes remain build output. The infra convention sets NullAway
`TreatGeneratedAsUnannotated=true` for generated Q paths, whose nested paths may intentionally be null;
handwritten infra retains its existing null checks ([NullAway configuration](https://github.com/uber/NullAway/wiki/Configuration#treat-generated-as-unannotated)). One `config.QueryDslConfig` in library infra provides the shared,
transaction-scoped-EntityManager-backed `JPAQueryFactory`; every BC infrastructure adapter uses that factory.

The identity lookup DAO projects IDs with the same exact nickname and onboarding predicates. Social list/exists
and delete operations use QueryDSL over scalar JPA entities. Library folders, bag rows, memberships and owner rows
now have scalar JPA mappings, without ORM relationships or cascades: the existing database FKs, including the
deferred folder self-FK, retain their effects. Library reads project rows without retaining a managed membership
graph. Save still computes a domain snapshot diff and updates only changed rows, preserving IDs and timestamps.
Explicit flushes put deletions before replacement inserts, Track inserts before bag FKs and bag inserts before
membership FKs. Scalar persisted records are detached after flushing so a same-transaction remove/re-add sees
fresh database rows. No Flyway migration or schema change is introduced.

Native SQL is deliberately retained only where PostgreSQL semantics are required:

| Location | Statement / reason |
|---|---|
| `library.repository.jpa.custom.impl.JpaLibraryOwnerRepositoryCustomImpl` | `INSERT ON CONFLICT DO NOTHING` followed by owner-row `FOR UPDATE`: preserve concurrent first-write fencing and deletion serialization |
| `library.repository.TrackRepositoryImpl.lockOwner` | Transaction advisory lock with owner hash: preserve quota serialization and lock order |
| `social.repository.SocialRepositoryImpl.lock` | Transaction advisory lock: preserve serialization of social mutations |
| `social.repository.jpa.custom.impl.JpaSocialFriendshipRepositoryCustomImpl.settings` | `ON CONFLICT DO UPDATE`: concurrent settings writes remain atomic even without the advisory lock |
| Same fragment, `request` | `ON CONFLICT DO UPDATE` of status only: preserve the first request timestamp |
| Same fragment, `befriend` | UUID `LEAST/GREATEST`, `ON CONFLICT DO NOTHING`: canonical pair and original friendship timestamp, including concurrent reversed requests |

Each native statement has a one-line feature comment. Find-then-save is not substituted for an upsert. Java-side
friendship predicates compare canonical UUID text, matching PostgreSQL unsigned UUID ordering rather than
`UUID.compareTo` signed-long order. The account-liveness fence and upload journal → PUT → advisory lock → quota →
upload flush → bag insert → claim order stay unchanged; bag insertion is explicitly flushed before claim.

ArchUnit `NO_CONTEXT_JDBC` forbids JdbcTemplate, JdbcClient and NamedParameterJdbcTemplate in BC code;
`QUERYDSL_ONLY_IN_INFRASTRUCTURE` confines QueryDSL dependencies to `..infrastructure..`. Negative fixtures
prove the bans detect each JDBC API and an application-layer QueryDSL leak. The focused persistence tests cover
membership re-add, parent/child depth updates, subtree cascades, deferred folder FK ordering, atomic social upserts
and statement counts on the library GET service and friends paths. Existing derived queries and JPQL stay intact.

### Pre-existing native SQL scope

The planner explicitly grandfathered pre-existing native SQL outside the four converted adapters.
The new placement requirement applies only to SQL introduced or moved by PR B; no new placement rule
forces relocation of older native SQL. In particular, ConversationRepositoryImpl retains its upserts,
lock ordering, hashtext/unnest and SKIP LOCKED purge unchanged. A future scoped change may review the
following 16 baseline files (including the two converted library adapters). The initial audit counted
19 files in the working tree, which also included the two new custom implementations and the
converted SocialRepositoryImpl advisory-lock query:

- `apps/server/contexts/studio/studio-infra/src/main/java/com/jeeklee/loft/studio/infrastructure/repository/jpa/JpaStudioEventRepository.java`
- `apps/server/contexts/studio/studio-infra/src/main/java/com/jeeklee/loft/studio/infrastructure/repository/jpa/JpaStudioRepository.java`
- `apps/server/contexts/studio/studio-infra/src/main/java/com/jeeklee/loft/studio/infrastructure/repository/jpa/JpaStudioAnnouncementRepository.java`
- `apps/server/contexts/studio/studio-infra/src/main/java/com/jeeklee/loft/studio/infrastructure/repository/StudioEventRepositoryImpl.java`
- `apps/server/contexts/studio/studio-infra/src/main/java/com/jeeklee/loft/studio/infrastructure/repository/StudioRegularsRepositoryImpl.java`
- `apps/server/contexts/studio/studio-infra/src/main/java/com/jeeklee/loft/studio/infrastructure/repository/StudioBanRepositoryImpl.java`
- `apps/server/contexts/notification/notification-infra/src/main/java/com/jeeklee/loft/notification/infrastructure/repository/jpa/JpaNotificationRepository.java`
- `apps/server/contexts/notification/notification-infra/src/main/java/com/jeeklee/loft/notification/infrastructure/repository/NotificationPreferenceRepositoryImpl.java`
- `apps/server/contexts/notification/notification-infra/src/main/java/com/jeeklee/loft/notification/infrastructure/repository/NotificationRepositoryImpl.java`
- `apps/server/contexts/library/library-infra/src/main/java/com/jeeklee/loft/library/infrastructure/repository/TrackRepositoryImpl.java`
- `apps/server/contexts/playback/playback-infra/src/main/java/com/jeeklee/loft/playback/infrastructure/repository/jpa/JpaPlaybackChannelRepository.java`
- `apps/server/contexts/social/social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/repository/jpa/JpaBlockRepository.java`
- `apps/server/contexts/social/social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/repository/BlockRepositoryImpl.java`
- `apps/server/contexts/social/social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/repository/ConversationRepositoryImpl.java`
- `apps/server/contexts/bulletin/bulletin-infra/src/main/java/com/jeeklee/loft/bulletin/infrastructure/repository/jpa/JpaNoticeReaderRepository.java`
- `apps/server/contexts/social/social-infra/src/main/java/com/jeeklee/loft/social/infrastructure/dao/MessageDaoImpl.java`

### Statement-count regression evidence

A datasource execution proxy counts JDBC and Hibernate statements alike on the service paths used by
GET library and the friends list. Against immutable PR A sources and PR B, the populated library GET
measured **9 → 9**, friend-ID lookup **1 → 1**, and the friends list with one visible friend **6 → 6**.
The integration regression test enforces these measured ceilings; the read paths add no statements.
