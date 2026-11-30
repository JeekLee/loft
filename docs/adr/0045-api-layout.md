# ADR-0045: API layout

- Status: Accepted
- Date: 2026-11-25

## Context

BC API modules mix OpenAPI interfaces, controllers, wire types and configuration in their root packages. Like infrastructure (ADR-0037) and application (ADR-0040), API modules should have predictable role packages without changing HTTP contracts.

## Decision

ADR-0051 extends `api` to the only module a BC exposes to the outside, including inbound
integration events. `api.event` contains consumer-defined records and named integration listeners.

Under `com.jeeklee.loft.<bc>.api`, use these direct subpackages:

| Package | Contents |
| --- | --- |
| `api` | OpenAPI-annotated `*Api` interfaces |
| `controller` | `*Controller` and controller-only helpers (`*Ids`, `CurrentActor`) |
| `request` | Request bodies, forms and params, including `*Requests` holders |
| `response` | Response bodies and views, including `*Responses` holders |
| `event` | Consumer-owned records and named integration listeners, including identity account-deleted socket revocation |
| `config` | API module `@Configuration`, `@ConfigurationProperties` and `*ApiGroupConfig`, including `SocialDefaults` (a configuration class) |

Keep helpers package-private where possible. Placement applies to top-level types; nested records/enums stay with their owner, including the existing `FriendRequests.Result`. Every new production package is `@NullMarked`, enforced by `PACKAGES_ARE_NULL_MARKED` ([ADR-0050](0050-null-marked-packages.md)). Root `package-info` remains allowed.

Existing feature packages are deliberate exceptions:

| Package | Types / responsibility |
| --- | --- |
| `identity.api.auth` | JWT/OAuth endpoints, issuance adapters and family logout hooks |
| `identity.api.dev` | `DevLoginController`, `DevLoginRequest`; profile-restricted development login |
| `studio.api.e2e` | `E2eStudioEventClock`, `E2eStudioEventClockController`; existing profile-restricted clock fixture |

`AdminBootstrapProperties` belongs in `identity.api.config`; support/security owns the stateless chain; runnable assembles technical authentication cutover wiring. Test-fixture `identity.api.support` is not production code and is outside these placement rules.

## Enforcement and consequences

`ArchitectureRules.API_LAYOUT` checks direct role/feature packages, interface/controller/request/response naming, `@RestController`, configuration and configuration properties. Self-tests cover compliant types, each violation and exact feature exceptions outside the application's component scan. Nested types and package metadata are excluded.

This is a package move: simple names, routes, security matchers, Spring component scan root and wire annotations stay unchanged. Only request/response factories and conversion methods called across the new package boundary gain public visibility; controller helpers and holder-internal factories retain their existing access. Slice tests import the moved controllers. There are currently no `packagesToScan`/`pathsToMatch` declarations in API group configurations; future scans must target the new controller/API packages. The generated OpenAPI document (including tag order) and web `schema.d.ts` must remain byte-identical.


## Final realtime boundaries

`api` is the BC exposed boundary for REST, WS, integration event and internal-call inbound adapters.
The generic role packages `api.realtime` (BodyCase decoder/handler) and `api.internal` (primitive synchronous
interfaces and implementations) join `api.event`; technical bean factories stay in `api.config`.
World is the first BC with the realtime role. Identity, social, studio and world internal interfaces are added
only for current callers. API domain isolation and API→other-BC-app/infra bans still apply. Outbound protobuf
encoding and socket queue adapters live in world infrastructure. See CONTEXT_MAP and the exception register for
the strict runnable boundary and exact protocol edges.

Playback realtime PR 6 follows the same API inbound ownership: request/margin registrar, primitive DTO protobuf mapping and name/JSON baseline/occupancy consumers belong to playback-api; the publisher belongs to playback-infra. Its app owns state/membership decisions and ports; infra owns the bounded pool, metrics and world internal API adapters. WorldPlaybackAccess exposes primitive reply fences and stage/sign enqueue commands; playback API never imports world app/domain. World stage facts use best-effort name/JSON delivery with social presence completion before notification (ADR-0051); no runnable stage bridge remains.

PlaybackEncoding is an app-owned pure byte-encoding contract supplied by the API PlaybackMessages mapper. The infra PlaybackPushes publisher uses that contract, so it never imports its own API. The old EMPTY-only runnable ServerMessages helper is test-only; its production owner is PlaybackMessages. API role checks allow a realtime *Requests class only when it implements RealtimeRouteRegistrar, with positive and negative fixtures.

JWT J2 cutover replaces the identity security/session feature packages with `identity.api.auth`: OAuth helpers, AuthApi/AuthController, issuance adapters and family logout hooks. These exact identity auth endpoint roles are allowed; ordinary BC endpoints keep api/controller role packages. No HTTP session package or BC-calling security SPI remains.

Synchronous producer bridges are ProfileEvents, BlockEvents, DirectoryEvents, AnnouncementEvents and AudienceEvents. Their names do not imply durability: existing transaction phases, fallback flags and callback executors remain deliberate. Runnable production has no realtime BC-internals allowance; required runtime ports are checked for exactly one bean in the unit gate.
