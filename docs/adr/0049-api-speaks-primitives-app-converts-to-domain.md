# ADR-0049: API speaks primitives; application converts to domain

## Status

Accepted — 2026-11-25. Enforced for all ten bounded contexts: identity, studio, social, notification, moderation,
bulletin, playback, track, voice and world, using the shared `API_DOMAIN_FREE_CONTEXTS` lists.

## Decision

BC API modules depend on their application module, never a domain module. Application modules
declare their domain dependency as `implementation`, so an API cannot obtain domain types
transitively. Controllers pass String ids, String enum values, primitives and application DTOs;
application entry points construct domain ids with the domain's existing constructor/factory.
Application results used by presentation contain primitive values and application DTOs, never
aggregates, value objects, ids or domain enums. Internal typed use cases remain available to
application collaborators; distinct presentation entry-point names avoid overload resolution
requiring a domain class on the API compile classpath.

Do not copy domain enums into application enums. A crossing domain enum has `static of(String)`;
application code uses that factory and emits `name()` Strings. Existing wire ids such as studio
designs retain their existing lower-case id factory and representation. Unknown enum inputs retain
their previous error: Jackson's unknown plate color is 400 COM-400, while gathering forms and
studio designs retain GTH-013 and STU-029. Output-only enums are not reparsed.

Parsing and validation that requires a BC error code belongs to application/domain code. API code
may use shared error codes and application exception types, but cannot import domain error enums.
Malformed path ids preserve the original status, code and error body: ordinary studio/application
ids produce 404 COM-404, regular member ids 400 STU-023, and announcement ids 404 STU-038.
Identity lifecycle lookups retain their existing malformed-id, missing-account and onboarding rules.
`@CurrentUserId String callerId` and `@RequireAuthority` remain the presentation authority surface.

The conversion boundary must preserve transaction propagation and synchronization. Primitive
presentation entry points are unannotated facades: construct domain arguments and finish ordered
request parsing first, then call a separate proxied transactional use-case bean (the ADR-0038
facade/Transactions pattern). Never put a moved parser behind transaction or advisory-lock advice,
and never use self-invocation to cross the transactional boundary. Existing typed use-case beans
retain their original transaction annotations, including read-only and repeatable-read attributes. Password
hashing, design cooldown monitors and event invitation fan-out retain their separate transactional
collaborators. Connectors use primitive application queries and DTOs; batch reads and existence-only
queries remain batch reads and existence-only queries. Event consumers can read primitive payload
accessors without depending on another context's domain. The composition root has no production BC-internals exception; typed composition fixtures remain test-only.

Announcement facades preserve argument evaluation order: caller, studio id for admin operations,
announcement id when present, form/date parsing, then version. All these conversions precede the
transactional collaborator, so a malformed studio always wins over malformed announcement content.
Plate String binding canonicalizes integer JSON tokens (including negative zero) while preserving
quoted strings; the shared framework-free EnumValues helper applies each enum's existing coercion
policy. Gathering kinds retain strict names and studio designs retain their lower-case wire ids.

## Enforcement and contract

`loft.module-boundaries` rejects production API → domain project edges for migrated contexts.
`ArchitectureRules.apiDoesNotDependOnDomain` rejects all domain class dependencies from their
API packages. The shared `scripts/test-api-domain-boundary.sh` runner proves both forbidden project-edge
rejection and hidden-domain import compilation failure for every context; ArchitectureRulesSelfTest
proves the same ArchUnit rule rejects negative fixtures.
Tests that exercise real domain fixtures may declare `testImplementation` dependencies; identity's
existing shared test fixtures retain their test-only domain export. These never enter API production
compile classpaths.

String fields that replace domain enums declare `@Schema(allowableValues = {...})`. The explicit
field → domain enum map in `EnumSchemaContractTest` checks exact constant order and values,
including pre-existing announcement state metadata. Narrow wire subsets (PENDING applications,
CANCELLED takedown responses) retain their existing schema customization. Generated OpenAPI JSON
and web schema bytes must remain identical; verify SHA-256 before/after and run web `gen:api`.
HTTP parser tests check status, code, message and the complete error envelope through the production
MVC advice. Integration tests are outside this refactor's requested gates.
