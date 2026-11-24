# ADR-0041: bean style: @Service, constructor injection via Lombok

## Status

Accepted — 2026-11-24.

## Subsequent decision

ADR-0042 removes the five launched flags. VoiceService is now an unconditional `@Service`,
and the root `*Feature` allowance and VoiceService stereotype exception below are retired.
Profile and transaction boundaries remain unchanged.

## Context

Lombok is already available in every server module. Assignment-only constructors and
overloaded production/test constructors obscure a bean's full dependency list. Application
services mix `@Component` and `@Service`, and several services receive dependencies in setters.

## Decision

- Spring beans in `<bc>.application.service..` use `@Service`. Infrastructure, API and
  configuration beans retain their existing stereotypes. VoiceService remains a conditional
  `@Bean`: voice-app excludes Spring Boot, and this refactoring adds no dependency.
- Inject dependencies through `private final` fields and `@RequiredArgsConstructor`.
  Remove assignment-only constructors and production constructors used only as test seams.
  Tests supply all dependencies directly or through test builders.
- `@Autowired` is forbidden throughout main server code. `Qualifier` and `Value` on fields
  are copied to generated constructor parameters by `apps/server/lombok.config`.
- Factories supply random generators, staging paths, transaction configuration and owned
  resource adapters. Resource ownership and shutdown stay explicit. Lifecycle callbacks
  register listeners and start existing timers after dependency injection, before publication;
  they do not inject dependencies. Constructor-time validation remains startup validation.
- Preserve feature conditions, profiles, named bean references and transaction/advisory proxies.
  No lazy dependency is introduced to conceal a cycle.
- ArchUnit rejects `@Autowired`, application beans without `@Service`, and stereotype beans
  with multiple constructors. A stereotype with final instance fields must have a single
  Lombok-generated constructor (`lombok.Generated`, emitted by the existing config). Stateless
  beans without final instance fields may retain the implicit default constructor. This is a
  bytecode predicate, not an assertion that arbitrary Java constructor bodies can be analyzed.
- All named exceptions, including historical module and placement exceptions, live in the
  [architecture exceptions register](../ARCHITECTURE_EXCEPTIONS.md). Add an entry whenever
  widening an exception list; the service stereotype exception list is checked against it.

## Consequences

The dependency list is visible in the fields and tests exercise the same complete constructor
as Spring. New code cannot silently reintroduce setter injection or overload constructors for
test defaults. Spring Boot remains absent from app modules. Factories and lifecycle hooks
need explicit tests for startup and shutdown ordering; the existing feature-off and realtime
integration tests remain the behavior gate.
