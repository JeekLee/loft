# ADR-0044: runtime non-null via Lombok @NonNull on components

## Status

Accepted — 2026-11-25.

## Context

Runtime non-null is a domain rule, independently of database NOT NULL constraints.
JSpecify's package-level nullness and NullAway provide static checking but do not reject
null supplied at runtime. Repeating `Objects.requireNonNull` in compact constructors
separates a component's declaration from its nullability contract.

## Decision

- Every reference component of a domain or `application.dto` record declares either
  `lombok.NonNull` or JSpecify `@Nullable`. Primitive components need neither.
  `@NonNull` generates a `NullPointerException` check in the canonical constructor,
  before compact-constructor validation. Empty compact constructors are removed.
  Existing explicit null guards that throw domain errors remain in place: Lombok
  recognizes those guards and does not replace their exception behavior (announcement
  title/body, event title/description and door intro).
- Use `@NonNull` on a constructor parameter for hand-written constructors, or on a
  field consumed by Lombok's generated constructor. A plain method precondition may
  also use a parameter annotation. Keep `Objects.requireNonNull` for narrowing nullable
  state and checking returned values; these are different from component declarations.
- Absence in stored state is `@Nullable T`, never an `Optional<T>` field or component.
  Method returns may use `Optional<T>`. User's `nicknameIfSet()` / `avatarIfSet()` and
  Report's `detailText()` expose convenient Optional-returning views of nullable state.
  Playback transitions and MP3/media DTOs carry nullable values directly. A report's
  blank detail still normalizes to null after stripping whitespace.
  Playback duration parameters use `@Nullable Integer` instead of `OptionalInt`,
  retaining the existing missing/out-of-range duration errors and validation order.
- ArchUnit enforces explicit record nullability and prohibits Optional fields in domain
  and application DTO packages. It reads CLASS-retained `lombok.NonNull` on the backing
  field and JSpecify's runtime type-use annotation on its annotated type. Self-tests
  prove an unannotated reference fails, annotated/nullable/primitives pass, and Optional
  record components and ordinary fields fail.
- Keep Lombok's default NPE type. Generated messages name the component as
  `x is marked non-null but is null`; they replace former hand-written messages.
  NullAway remains enabled at ERROR. Error Prone 2.52.0's `StringConcatToTextBlock`
  suggestion is disabled because it crashes on source-less Lombok null-check literals;
  the exception is tracked in ARCHITECTURE_EXCEPTIONS.

## Consequences

Nullability is visible next to every covered component. Non-null checks precede other
canonical-constructor validation, including components previously checked implicitly
by a copy, normalization or dereference. Domain callers use null for absent stored
values and Optional only at return boundaries. Wire DTOs, OpenAPI, generated TypeScript,
protobuf and database definitions retain their contracts.

Accepted precedence change (planner ruling, PR #652 review): an input that is both null
in a non-null component and invalid in another way now fails with the null NPE instead
of the domain error that used to run first (e.g. `QueueItem` with a null id on a
playlist perform item: formerly `PLY-017`, now NPE; `FloorMap` null info before grid
size). Inputs with a single defect behave as before, and NullAway already rejects null
arguments from Loft code at compile time.
