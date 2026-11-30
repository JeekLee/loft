# Architecture exceptions register

JWT J1 (ADR-0053): identity.api.auth is an identity-only API feature package for dormant token
issuance. Existing identity.api.security session classes remain until J2. No dependency edge or
production chain changes; support/security verification has no bounded-context dependency.
TokenIssuance is the one additional constructor-created application.service exception in J1;
it cannot be a lazy bean because EventRegistry eagerly resolves every bean. Remove this exact
exception when J2 registers the signing/storage/account adapters and the service.

Living register of explicit exceptions and rule boundaries across server ArchUnit and Gradle
module rules. Update this table in the same change as an exception list. Ordinary allowed
dependencies remain defined by [CONTEXT_MAP](CONTEXT_MAP.md); this register explains rule
boundaries rather than duplicating its dependency matrix. Effort is a rough engineering estimate.

| Rule | Exception (class/package/file count) | Why it exists today | How it could be resolved | Effort | ADR |
| --- | --- | --- | --- | --- | --- |
| PACKAGES_ARE_NULL_MARKED / productionSourcePackagesAreNullMarked | Generated `com.jeeklee.loft.protocol..`; test/test-fixtures excluded by production importer | Generated protobuf code is not handwritten; source coverage applies to production packages | Preserve generator ownership; never edit generated build output | Deliberate | [0050](adr/0050-null-marked-packages.md) |
| Gradle test-only domain access | identity API test fixtures; connector tests with real identity/studio domain fixtures | Fixtures exercise internal use cases; no production API domain edge is allowed | Prefer primitive DTO fixtures when independently useful | Small | [0049](adr/0049-api-speaks-primitives-app-converts-to-domain.md) |
| API_LAYOUT | `identity.api.security`, `identity.api.session`, `identity.api.dev`, `studio.api.e2e`; generic `api.internal` and `api.realtime` roles are now permitted | Identity-specific authentication/session and profile-specific adapters remain cohesive; generic security chain, filters, realtime authentication hooks and CSRF configuration live in support/security (ADR-0047) | Preserve explicit boundaries; a new feature package needs an ADR/rule update | Deliberate | [0045](adr/0045-api-layout.md) |
| API_LAYOUT | Nested types, root package-info; test-only identity `api.support` excluded from production imports | Holders retain their wire names and nested types, and fixtures are not production API | Promote nested types only when independently useful | Per-type small | [0045](adr/0045-api-layout.md) |
| APPLICATION_BEANS_ARE_SERVICES | `VoiceService`: **0 remaining exceptions** | Resolved: unconditional `@Service` with `@RequiredArgsConstructor`; voice-app uses spring-context | No work left | Done | [0042](adr/0042-launched-feature-flags-removed.md) |
| APPLICATION_LAYOUT | `world.application.actor` (1 package; only WorldActor public) | Non-Spring actor engine and tightly coupled internal state are one unit | Preserve deliberate engine boundary; extract only independently useful pure types | Large if split | [0040](adr/0040-app-layout-dto-enums-exception.md) |
| APPLICATION_LAYOUT | Root `*Feature` constants: **0 remaining classes** | Resolved: launched flags removed; allowance removed | No work left | Done | [0042](adr/0042-launched-feature-flags-removed.md) |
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
| COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME / Gradle runnable dependencies | one explicitly enumerated remaining `api.realtime` class (`WorldAudienceBeans`, until PR 10); runnable → BC app modules and explicit identity/studio/social/notification/moderation/playback/world/voice domain modules | Realtime adapter joins actors, sockets and app ports | Move each remaining adapter into its owning BC in PRs 6–11 | Large | [0011](adr/0011-per-bc-modules-connectors-pattern.md) |
| SHARED_KERNEL_IS_INDEPENDENT / STORAGE_IS_INFRASTRUCTURE / module and classpath rules | `shared.setting.storage..`, `shared.setting.database..`, `shared.setting.redis..`, `shared.support.concurrency..`, `shared.support.security..`, `shared.support.event..`, `shared.support.realtime..` (7 technical package trees) | Technical shared modules deliberately use frameworks; kernel stays JDK/Lombok/JSpecify only | Preserve independent module checks; do not widen kernel | Medium if reorganized | [0038](adr/0038-declarative-transactions-and-advisory-locks.md) |
| DOMAIN_IS_FRAMEWORK_FREE / domain classpath | Stateless domain `@Service` beans (stereotype only) | Domain services may be Spring-registered without framework behavior | Keep documented exception or explicitly assemble pure services | Small | [0001](adr/0001-modular-monolith-layer-modules.md) |
| NullAway initialization (`lifecycle-state`) | world-infra runtime.WorldRuntime and MicrometerPlaybackMetrics (2 generated constructors) | Owned actor/listener state and meter handles initialize in afterPropertiesSet before bean publication; only `NullAway.Init` is suppressed | Extract immutable prebuilt resource holders if lifecycle complexity grows | Medium | [0041](adr/0041-bean-style-service-lombok-constructor-injection.md) |
| Logger categories, historical #647 | Pinned `loft.library` topics: **0 remaining classes** | Resolved on the parent app-layout branch: logger categories now follow `track` packages | No work left; retain history to prevent accidental reintroduction | Done | [0039](adr/0039-track-bounded-context.md) |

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
| `com.jeeklee.loft.api.realtime.InboundBudget` | `ratePerSecond`, `burst`, `closeAfter` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.api.realtime.PlaybackMessages` | `worldId`, `hallFloor` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.api.realtime.RealtimeWebSocketConfig` | `allowedOrigins` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.api.realtime.SocketCommandThrottle` | `limit` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.social.infrastructure.external.world.WorldFriendPresence` | `wait` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.world.api.realtime.WorldGateway` | `worldQueries`, `worldJoins` | Same raw type and canonical name; qualifier bean name or descriptive prefix + type |
| `com.jeeklee.loft.moderation.infrastructure.external.world.WorldReportContextSource` | `wait` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.local.LocalObjectStore` | `root` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.oci.SdkOciStorageClient` | `namespace`, `bucket` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.scheduler.ObjectRemovalSweeper` | `interval` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |
| `com.jeeklee.loft.shared.setting.storage.scheduler.OciParCleanup` | `firstDelay`, `interval` | Non-bean value/configuration (`@Value` or primitive/boxed/String/Duration/Path) |

Single clocks, infrastructure dependencies, collections, providers, and acronym-leading types have no named exemptions. `JPAQueryFactory` and `URI` retain their leading capitals by `Introspector.decapitalize`; this is the canonical rule, not an exception.

ADR-0047: BC API → shared:support:security is the narrow caller/authority annotation exception. Domain/app remain excluded. Support depends on no BC: identity implements AuthorityVerifier, AccountSecurityPolicy and SecurityChainCustomizer; runnable implements SecurityErrorWriter. Support owns mechanism and chain; BCs answer through SPIs. SecurityConfig, account-state and exception filters, handshake admission and session-liveness checks live in support/security. The only added shared-module edge is support/security → support/realtime for its hooks; Google OAuth and SessionLogout stay in identity, and IDN-004 is exposed through an identity-app exception.

ADR-0049: API_DOMAIN_FREE_CONTEXTS covers all ten bounded contexts: identity, studio, social, notification, moderation, bulletin, playback, track, voice and world in both Gradle and ArchUnit. Their production APIs have no domain dependency exceptions. Social fallback application-port wiring now lives in infrastructure.config; application parsing helpers retain the old HTTP error policies.

## ADR-0049 API/domain cut: playback, track, voice, world

These four API modules have no production domain dependency; Gradle and ArchUnit enforce the explicit `API_DOMAIN_FREE_CONTEXTS` lists. Playback's `CurrentActor` and API `PlaybackIds`, and track API `UploadIds`, are resolved by application services instead. No new production exception is needed.

`track-api` tests keep an explicit test-only track-domain dependency to assert aggregate state after upload writes. Playback infra tests keep test-only track/world domain dependencies for existing real adapter fixtures, and voice infra tests keep test-only world-domain fixtures. Runnable's explicit playback/world/voice domain dependencies remain under `COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME`; track-domain is test-only.
# Integration events (ADR-0051)

`shared/support/event` is technical infrastructure, excluded from the framework-free kernel
rules and mapped to `:shared:support:event`. Unlike general support modules, BC API modules
may consume it to declare inbound listeners; app/domain cannot. Its only project dependencies
are kernel and setting/database. PostgreSQL-specific JDBC is deliberate for transactional
sequence allocation, SKIP LOCKED, leases, receipts and cleanup; it is not a BC JDBC exception.
The runnable owns composition and uses its test-fixtures contract checker only in tests.
Identity account deletion is the first production producer/consumer; it introduces no cross-BC event Java type dependency.


ADR-0052 / ADR-0043: support/realtime may depend on the protocol Java module for the single
protobuf envelope, and BC APIs may consume support/realtime for handler registration. This is
the sole support → protocol exception; no BC dependency is allowed. Its authentication hooks
are implemented by support/security adapters. Identity API retains its message/session adapters,
while the remaining BC handlers stay in runnable `api.realtime`
under `COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME`. API → own infra edges are removed in every configuration; runnable owns production `runtimeOnly` assembly. The all-configuration SCC
check excludes only automatic own-main/own-fixture java-test-fixtures edges.

Identity realtime extraction narrows `COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME` to
`RUNNABLE_REALTIME_ADAPTERS`, now an explicit 1-class list (including their nested classes), rather than
a package-wide exemption. The production test requires a non-empty exact match, so adding a new adapter
or restoring `IdentityRealtimeHandshake`, `RealtimeLoginCheck`, `RealtimeLoginRevocation` or the typed
`RealtimeSessionAttributes` facade fails. Primitive attributes stay in support/realtime; remaining BC
handlers convert their own ids. Identity API depends on support/realtime and support/event; identity infra
implements app-owned outbound ports using those modules. App/domain have no support dependencies.
See ADR-0051 for the first producer and accepted deletion-close dispatch latency.

World inbound extraction removes `WorldGateway`, `StudioEntryRequests`, `WorldBlocks`, `WorldMessages`,
`WorldOutbound`, `WorldDelivery`, `WorldRealtime`, `WorldFriendPresence`, `WorldReportContextSource` and
`WorldStudioOccupancy` from the previous 24-class list. The exact, non-empty 1-class production whitelist remains
checked; restored world gateway/host and identity adapters are negative fixtures, and retained WorldAudienceBeans is the
positive fixture after PR 11. PR 9 shrinks the exact nonempty allowlist from three to two: VoiceAccountRemoval
and WorldAudienceBeans. Restored notification and studio pushers fail the rule.
PerformFriendPresence, PerformStageEvents and the social pushers are forbidden in runnable production;
legacy stage classes remain test-only base fixtures with their original assertions, alongside tests of the real new path.
Runnable production cannot reach any world app, domain or infrastructure type; it uses world API only. Primitive internal
interfaces and their nested records are checked for app/domain/infra-free signatures; API→other-BC-app and
API→infra remain forbidden by Gradle in every configuration.

World API owns protobuf inbound decoding and named consumers; world app owns join/block/navigation policy.
World infra owns protobuf encoding, FIFO delivery, runtime, lifecycle, metrics and the bounded admission executor.
Only `world.api.realtime`, `world.infrastructure.external.realtime`, `playback.api.realtime`, `social.api.realtime` and `studio.api.realtime` gain a BC→protocol package allowance;
Gradle restricts the project edge to world API/infra, playback API, social API and studio API. Shared support/realtime retains its existing protocol edge.
Infra may call mapped BC API internal boundaries; legacy infra→app edges stay until their owning PRs.
Socket registration uses the primitive app delivery port and a generic transport connection lookup; infra→own API and API→infra remain forbidden.

Producer API legacy bridges plus the synchronous name/JSON registry path preserve all existing event durability,
after-commit ordering and fallback flags. Consumer records live in world API, with one active route per fact.
No world consumer is added to the durable identity account-deleted stream. The existing identity socket deletion
consumer and its accepted dispatch latency remain unchanged.

The root test compile edges to world infra and moderation infra serve full actor/socket/removal/resync/report
composition regressions. Encoder/FIFO, decoder, social presence and notification occupancy unit tests moved to
owning modules; API tests never depend on infra. The remaining root tests use test-only typed fixture adapters
which delegate to the actual world API/app implementations, without retaining production handlers. Root main
compilation remains infra-free and production assembly stays runtimeOnly. These explicit composition-test edges
and all configurations participate in the unchanged SCC task.

Playback realtime PR 6: playback.api.realtime owns BodyCases REQUEST_PLAYBACK / PERFORM_MARGIN_REPORT, protobuf mapping through primitive app DTOs/ports; the app publisher is implemented in playback infra. Only this playback package gains protocol access; bounded playback-push and MicrometerPlaybackMetrics move to playback infra. Baseline/occupancy consumer records are in playback.api.event, on the existing in-process name/JSON path. Stage/sign commands use playback infra → world.api.internal.WorldPlaybackAccess. PR 7 replaces world legacy stage publishing and migrates both social/notification subscriptions together with the presence completion prerequisite. The existing boot sweep and loss-tolerant non-replay semantics remain.

PlaybackEncoding is an app-owned pure byte-encoding contract supplied by the API PlaybackMessages mapper. The infra PlaybackPushes publisher uses that contract, so it never imports its own API. The old EMPTY-only runnable ServerMessages helper is test-only; its production owner is PlaybackMessages. API role checks allow a realtime *Requests class only when it implements RealtimeRouteRegistrar, with positive and negative fixtures.

Realtime PR 8 retains the already minimal WorldAudienceBeans duration for moderation PR 10. Studio
announcement and gathering consumers live in studio-api/event; their protobuf mapping/coalescing lives in
studio-api/realtime behind app-owned ports, with the one-second scheduler in studio-infra. Delivery uses the
common outbound registry and the same per-connection FIFO, including unjoined tabs. The producer-side
LegacyDirectoryEvents bridge remains in studio API; world StudioEventRelay remains the projection consumer
with its existing retry/reconcile/readiness protocol. Runnable gains a test-only studio-infra edge for the
actual producer/consumer/delivery composition and base encoder comparison; production retains runtimeOnly.

Realtime PR 9: notification.api.event.NotificationPushEvents consumes notification.view-changed;
notification.api.realtime owns the unchanged full DTO/unread protobuf mapper. Only that notification
package gains protocol access. NotificationChangePushes retains synchronous after-commit dispatch under
the existing delivery lock; NotificationPushDeliveryAdapter uses the common outbound registry and
existing socket FIFO, including unjoined tabs. No business writer, boot sweep or stage prerequisite changes.
NotificationSocial is a JDK-only social.api.internal query contract; notification occupancy continues
through WorldAccess. Runnable adds only a testImplementation notification-infra fixture edge. API-to-infra
and cross-BC API-to-app restrictions remain; SCC verification includes every configuration.
WorldAudienceBeans already contains only the moderation 500 ms setting and stays for PR 10.

### Realtime PR 11: voice legacy deletion listener

The composition-root realtime allowlist shrinks from two to exactly one class,
`WorldAudienceBeans`, retained for PR 10 and used as the positive fixture. Restoring
`VoiceAccountRemoval` to runnable now fails the rule. The existing rule is removed only
when the moderation move also lands.

Temporary module exception: only `:voice:voice-api` may declare an `implementation`
dependency on `:identity:identity-app`, solely for
`voice.api.event.VoiceAccountRemoval` → `identity.application.event.UserDeletedEvent`.
No identity-domain dependency is added. This preserves the legacy AFTER_COMMIT delivery
path until PR 12; using the order-0 name/JSON legacy bridge or the durable account-deleted
outbox would change delivery ordering/timing. Voice keeps the base removal call, executor,
error handling, duplicate behavior, logs and metrics. The listener has explicit ordering
immediately before default-order legacy listeners to preserve its former runnable-first
registration position, after the order-0 world removal bridge. SCC checks still inspect
all configurations, including this edge and tests; identity has no voice dependency.

The design durable removal job is proposal-only: no outbox listener, job table, retry loop,
transaction change, deduplication or migration is introduced here.
