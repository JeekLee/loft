# Architecture exceptions register

Living register of explicit exceptions and rule boundaries across server ArchUnit and Gradle
module rules. Update this table in the same change as an exception list. Ordinary allowed
dependencies remain defined by [CONTEXT_MAP](CONTEXT_MAP.md); this register explains rule
boundaries rather than duplicating its dependency matrix. Effort is a rough engineering estimate.

| Rule | Exception (class/package/file count) | Why it exists today | How it could be resolved | Effort | ADR |
| --- | --- | --- | --- | --- | --- |
| PACKAGES_ARE_NULL_MARKED / productionSourcePackagesAreNullMarked | Generated `com.jeeklee.loft.protocol..`; test/test-fixtures excluded by production importer | Generated protobuf code is not handwritten; source coverage applies to production packages | Preserve generator ownership; never edit generated build output | Deliberate | [0050](adr/0050-null-marked-packages.md) |
| Gradle test-only domain access | identity API test fixtures; connector tests with real identity/studio domain fixtures | Fixtures exercise internal use cases; no production API domain edge is allowed | Prefer primitive DTO fixtures when independently useful | Small | [0049](adr/0049-api-speaks-primitives-app-converts-to-domain.md) |
| API_LAYOUT | `identity.api.auth`, `identity.api.dev`, `studio.api.e2e`; generic `api.internal` and `api.realtime` roles are now permitted | Identity-specific JWT authentication and profile-specific adapters remain cohesive; generic filters, token verification and realtime hooks live in support/security (ADR-0053) | Preserve explicit boundaries; a new feature package needs an ADR/rule update | Deliberate | [0045](adr/0045-api-layout.md) |
| API_LAYOUT | Nested types, root package-info; test-only identity `api.support` excluded from production imports | Holders retain their wire names and nested types, and fixtures are not production API | Promote nested types only when independently useful | Per-type small | [0045](adr/0045-api-layout.md) |
| APPLICATION_LAYOUT | `world.application.actor` (1 package; only WorldActor public) | Non-Spring actor engine and tightly coupled internal state are one unit | Preserve deliberate engine boundary; extract only independently useful pure types | Large if split | [0040](adr/0040-app-layout-dto-enums-exception.md) |
| APPLICATION_SERVICES_ARE_BEANS | `playback.application.service.StudioSignDebouncer` (1 public non-bean class) | Infra constructs this deterministic helper with its owned scheduler | Move to a dedicated app support role if that role is approved; keep current public API until then | Small | [0040](adr/0040-app-layout-dto-enums-exception.md) |
| APPLICATION_RECORDS_ARE_DTOS / APPLICATION_ENUMS_ARE_ENUMS / APPLICATION_EXCEPTIONS_HAVE_PACKAGE / APPLICATION_LAYOUT | Nested types (all owners; placement applies only to top-level types) | Sealed results, enum choices and local failures are cohesive with their owner | Keep deliberate convention; promote types only when independently shared | Per-type small | [0040](adr/0040-app-layout-dto-enums-exception.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `bulletin.infrastructure.repository.jpa.JpaNoticeReaderRepository` (1 grandfathered file) | Existing reader insert/upsert native query predates migration | QueryDSL for portable reads; retain documented PostgreSQL upsert fragment | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `studio.infrastructure.repository.jpa.JpaStudioEventRepository` (1 grandfathered file) | Existing event queries and locks | Migrate portable expressions with lock/concurrency tests | Medium | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `studio.infrastructure.repository.jpa.JpaStudioRepository` (1 grandfathered file) | Existing allocation/locking SQL | Preserve serialization while migrating portable queries | Medium | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `studio.infrastructure.repository.jpa.JpaStudioAnnouncementRepository` (1 grandfathered file) | Existing announcement retention queries | Migrate portable predicates; preserve batch limits | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `studio.infrastructure.repository.StudioEventRepositoryImpl` (1 grandfathered file) | Existing event persistence SQL | Split QueryDSL operations and PostgreSQL custom fragment | Medium | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `studio.infrastructure.repository.StudioRegularsRepositoryImpl` (1 grandfathered file) | Existing upsert semantics | Isolate ON CONFLICT in a custom fragment | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `studio.infrastructure.repository.StudioBanRepositoryImpl` (1 grandfathered file) | Existing ban upsert | Isolate PostgreSQL-specific statements | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `notification.infrastructure.repository.jpa.JpaNotificationRepository` (1 grandfathered file) | Existing bounded retention queries | Migrate with batch/expiry coverage | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `notification.infrastructure.repository.NotificationPreferenceRepositoryImpl` (1 grandfathered file) | Existing preference upsert | Move native upsert to custom fragment | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `notification.infrastructure.repository.NotificationRepositoryImpl` (1 grandfathered file) | Existing collapse, dedupe and retention SQL | Separate portable queries without changing collapse/lock order | Medium | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `playback.infrastructure.repository.jpa.JpaPlaybackChannelRepository` (1 grandfathered file) | Existing channel locking and persistence | Preserve channel-before-item locking when migrating | Medium | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `social.infrastructure.repository.jpa.JpaBlockRepository` (1 grandfathered file) | Existing block SQL | Migrate portable expressions with privacy tests | Small | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `social.infrastructure.repository.ConversationRepositoryImpl` (1 grandfathered file) | Upserts, unread/cursor updates, retention and liveness fence are outside the original conversion scope | Extract fragments gradually with race tests; preserve fences | Large | [0037](adr/0037-infra-layout-by-technical-role.md) |
| QUERYDSL_ONLY_IN_INFRASTRUCTURE / native SQL convention | `social.infrastructure.dao.MessageDaoImpl` (1 grandfathered file) | Existing message paging/counting SQL | QueryDSL for portable reads while preserving visibility/cursor semantics | Medium | [0037](adr/0037-infra-layout-by-technical-role.md) |
| Native SQL custom-fragment convention | `track.infrastructure.repository.jpa.custom.impl.JpaLibraryOwnerRepositoryCustomImpl` (1 file; owner insert + FOR UPDATE) | PostgreSQL ON CONFLICT creates lock row; row lock serializes library writes and reads | Retain documented PostgreSQL semantics; no portable replacement currently planned | Medium research | [0037](adr/0037-infra-layout-by-technical-role.md) |
| Native SQL custom-fragment convention | `social.infrastructure.repository.jpa.custom.impl.JpaSocialFriendshipRepositoryCustomImpl` (1 file) | PostgreSQL friendship/request ON CONFLICT operations | Retain isolated fragment with concurrency tests | Medium research | [0037](adr/0037-infra-layout-by-technical-role.md) |
| Advisory SQL placement | `shared.support.concurrency.PgAdvisoryLocks` (1 allowed class) | One technical component owns PostgreSQL advisory-lock SQL | Keep central owner; change only with locking architecture | Large | [0038](adr/0038-declarative-transactions-and-advisory-locks.md) |
| BC_SLICES_RESPECT_CONTEXT_MAP / TOP_LEVEL_PACKAGES_ARE_KNOWN / Gradle module boundaries | `api`, generated `protocol` (2 non-BC package roots); self test-fixture dependencies | Composition root assembles BCs; generated protocol is not a BC; fixture module depends on itself | Keep deliberate boundaries; new roots require table/rule changes | Small review | [0011](adr/0011-per-bc-modules-connectors-pattern.md) |
| SHARED_KERNEL_IS_INDEPENDENT / STORAGE_IS_INFRASTRUCTURE / module and classpath rules | `shared.setting.storage..`, `shared.setting.database..`, `shared.setting.redis..`, `shared.support.concurrency..`, `shared.support.security..`, `shared.support.event..`, `shared.support.realtime..` (7 technical package trees) | Technical shared modules deliberately use frameworks; kernel stays JDK/Lombok/JSpecify only | Preserve independent module checks; do not widen kernel | Medium if reorganized | [0038](adr/0038-declarative-transactions-and-advisory-locks.md) |
| DOMAIN_IS_FRAMEWORK_FREE / domain classpath | Stateless domain `@Service` beans (stereotype only) | Domain services may be Spring-registered without framework behavior | Keep documented exception or explicitly assemble pure services | Small | [0001](adr/0001-modular-monolith-layer-modules.md) |
| NullAway initialization (`lifecycle-state`) | world-infra runtime.WorldRuntime and MicrometerPlaybackMetrics (2 generated constructors) | Owned actor/listener state and meter handles initialize in afterPropertiesSet before bean publication; only `NullAway.Init` is suppressed | Extract immutable prebuilt resource holders if lifecycle complexity grows | Medium | [0041](adr/0041-bean-style-service-lombok-constructor-injection.md) |

Error Prone 2.52.0: `StringConcatToTextBlock` is disabled in `loft.java-conventions`
because its literal matcher throws `NoSuchElementException` on Lombok-generated
record `@NonNull` NPE messages (ADR-0044). This is a formatting suggestion; NullAway
and CheckReturnValue remain ERROR. Re-enable when the checker handles synthetic
source-less literals. No exception to the component-nullability or Optional-field
architecture rules is permitted.

Audit notes: no ArchUnit freeze store, `ignoreDependency`, or undisclosed violation baseline
exists in the server rules. `allowEmptyShould(true)` supports modules with no matching role;
ArchitectureTest separately asserts representative production classes were actually imported.
The native SQL rule is a placement/type rule, not a ban on every native query: the fourteen
grandfathered files above and two PostgreSQL custom fragments are explicit scope, not a
new claim of a SQL parser. ADR-0037's original sixteen-file historical baseline included
library adapters that have since been replaced/renamed; this register lists current files.

Suggested resolution order: preserve deliberate boundaries and PostgreSQL semantics; extract
small upsert fragments first, then portable DAO/retention reads, then event/notification
adapters, and finally the conversation concurrency paths. The world actor package remains a deliberate design boundary.

## Injected field naming (ADR-0046)

`INJECTED_FIELDS_NAME_THEIR_TYPES` detects value types and same-type multiplicity structurally; none of these names is an allow-list entry. Multiplicity compares raw type and canonical name, so distinct provider element types do not create an exception. These are the current named cases, excluding initialized internal state.

| Class | Fields retained or disambiguated | Structural reason |
| --- | --- | --- |
| `com.jeeklee.loft.playback.infrastructure.scheduler.StudioChannelSweeper` | `interval` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.track.application.service.TrackService` | `staging` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.voice.infrastructure.external.livekit.LiveKitRoomAdmin` | `removedCounter`, `absentCounter`, `failedCounter` | Same raw type and canonical name; qualifier bean name or descriptive prefix + type |
| `com.jeeklee.loft.voice.infrastructure.external.world.WorldVoiceDirectory` | `worldId` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.support.realtime.InboundBudget` | `ratePerSecond`, `burst`, `closeAfter` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.playback.api.realtime.PlaybackMessages` | `worldId`, `hallFloor` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketConfig` | `allowedOrigins` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.support.realtime.SocketCommandThrottle` | `limit` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.social.infrastructure.external.world.WorldFriendPresence` | `wait` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.world.api.realtime.WorldGateway` | `worldQueries`, `worldJoins` | Same raw type and canonical name; qualifier bean name or descriptive prefix + type |
| `com.jeeklee.loft.moderation.infrastructure.external.world.WorldReportContextSource` | `wait` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.local.LocalObjectStore` | `root` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.oci.SdkOciStorageClient` | `namespace`, `bucket` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.scheduler.ObjectRemovalSweeper` | `interval` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.scheduler.OciParCleanup` | `firstDelay`, `interval` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |

Single clocks, infrastructure dependencies, collections, providers, and acronym-leading types have no named exemptions. `JPAQueryFactory` and `URI` retain their leading capitals by `Introspector.decapitalize`; this is the canonical rule, not an exception.

## Current boundary rules

BC API may consume support/security for caller/authority annotations and token verification hooks.
Support has no BC dependency. JWT J2 (ADR-0053) registers TokenIssuance as a normal service;
there is no dormant issuance or constructor-created service exception. The composition root
owns authentication cutover wiring, error serialization and technical configuration only;
support/security owns the stateless chain.

All ten BC production APIs are domain-free (ADR-0049). There is no realtime exception to
`COMPOSITION_ROOT_USES_NO_BC_INTERNALS`: every runnable production package is forbidden from
using BC application, domain or infrastructure classes. Negative restoration fixtures remain.
Runtime infrastructure is assembled with runtimeOnly; API→own-infra is forbidden in every
configuration. All configurations participate in the SCC gate, excluding only automatic
own-main/own-fixtures self edges.

The retained test-only runnable edges to world, playback, moderation, social, studio and
notification infra exercise actual adapter/actor/socket/database composition and unchanged
base assertions. Typed realtime adapters and copied stage encoders are fixtures only.
Playback infra retains track/world domain fixtures, voice infra retains world-domain fixtures,
track API retains track-domain aggregate assertions, and identity API fixtures and social/studio
connector fixtures retain their existing domain/application test access. None is a production
source exception or a reason to weaken API boundaries.

Support/event is technical infrastructure (kernel + setting/database), not framework-free
kernel. BC API owns consumer subset records; producer types stay producer-internal.
ProfileEvents, BlockEvents, DirectoryEvents, AnnouncementEvents and AudienceEvents preserve
synchronous transaction phases, fallback flags, callback ordering and exception propagation.
These are intentional delivery semantics, not temporary dependency exceptions. Durable business
facts and best-effort stage facts retain the contracts in ADR-0051, including notification
snapshot/FIFO compatibility and drain-before-rollback requirements.

Support/realtime→protocol is the explicit envelope exception (ADR-0052/0043). Protocol access
is restricted to world API/infra and playback/social/studio/notification realtime API packages.
App/domain cannot consume support/event or support/realtime. Internal API signatures expose
primitives/DTOs, not app/domain/infra types. Existing mapped infra query adapters to other BC
application modules remain governed by CONTEXT_MAP; this cleanup does not expand or remove
unrelated query dependencies.
