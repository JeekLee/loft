# ADR-0040: App layout: dto/enums/exception

## Status

Accepted — 2026-11-24.

## Subsequent decision

ADR-0042 removes the five launched flags. VoiceService is now an unconditional `@Service`,
and the root `*Feature` allowance and VoiceService stereotype exception below are retired.
Profile and transaction boundaries remain unchanged.

## Context

Application services mixed Spring beans with data records, ports mixed interfaces with their
input/output records, and exceptions lived alongside repository and external-call ports.
Connectors `dev` account-app separates these technical roles into dto, enums and exception.

## Decision

Use the following packages under each `<bc>.application`:

| Package | Contents |
| --- | --- |
| `service` | Spring beans and their package-private helpers |
| `dto` | Service/port/DAO data carriers, inputs, results, caller context and sealed result families |
| `enums` | Application-level enums |
| `exception` | Application-level exceptions |
| `port` | External-call interfaces |
| `repository` | Aggregate persistence interfaces |
| `dao` | Read-only query interfaces returning `application.dto` types |
| `event` | Application event records |

Keep `port`; do not split it into Connectors' external/storage packages. Nested types stay
with their enclosing type, including port/repository/DAO interfaces and beans. Record, enum
and exception placement rules apply to top-level types only; nested types are never extracted.

World alone keeps `application.actor`: its single-threaded actor engine is deliberately
constructed outside Spring, and `WorldActor` is its only public top-level type. Its private
and package-private implementation types, including nested state records, remain there.
`WorldSettings`, `WorldCommand` and `EntryGrant` are DTOs; the old command package disappears.
Voice already has `dto.VoiceToken`, which stays there; it has no actor/command packages.

At an application root, public final `*Feature` constants classes are permitted only with
static final fields, private constructors and no methods. `VoiceFeature` preserves its existing feature-property contract without becoming a bean.
API-layer feature constants such as `ModerationFeature` remain outside this app rule.

## Consequences

Package/import moves preserve type names and behavior, including API schema names and wire
contracts. ArchUnit enforces bean-only public services, beans only in `service` (top-level classes; port interfaces that infra `@Bean` methods return are not counted), DTO/event record placement,
enum/exception placement, interface-only ports, allowed roles and the narrowly scoped
world actor and feature-constant exceptions. Every new package is null-marked.

`playback.application.service.StudioSignDebouncer` is the sole public non-bean service
exception: playback-infra `WorldStudioSigns` constructs this stateful helper directly.
`VoiceService` is a conditional bean from `VoiceInfraConfig.voiceService`; the rule recognizes
stereotypes and production `@Bean` factory return types. No annotation or runtime wiring changes.

All moved top-level types were already public. The moved `TrackView.of(UploadTrack)`
factory changes from package-private to public so services can keep using it across the new
package boundary; its implementation is unchanged.
