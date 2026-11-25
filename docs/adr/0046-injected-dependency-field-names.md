# ADR-0046: Injected dependency field names

- Status: Accepted
- Date: 2026-11-25

## Context

Constructor dependencies use inconsistent role aliases such as `accounts`, `users`, `world`,
`engine`, and `registry`. Naming a field after its declared type makes dependencies predictable
across Spring services, adapters, configuration, and Lombok-generated constructors.

## Decision

Use `Introspector.decapitalize(simpleTypeName)` for constructor-injected final instance fields of Spring stereotype
beans and configuration classes, and for repository classes returned by `@Bean` factories
with Lombok constructors. Two leading capitals remain capitals. Only fields without an initializer
are in scope, whether assigned by a Lombok or explicit constructor. Fields with an initializer
are internal state and keep meaningful role names; they do not participate in injected-type multiplicity.

Collections `List<X>`, `Set<X>`, and `Collection<X>` use the element's decapitalized name plus
`s`, or `List` if that name already ends in `s`. `ObjectProvider<X>` uses that element name plus
`Provider`. Other generic types use the raw type name. `Optional` fields remain forbidden
under ADR-0044.

Exceptions are structural, never a field-name allow-list:

- Multiple fields of the same raw type with the same canonical name use the qualifier/bean
  name or a descriptive prefix plus type. Distinct generic provider targets still use their
  distinct canonical names.
- Non-bean values (`@Value`, primitives/boxed primitives, `String`, `Duration`, `Path`) retain
  meaningful names. A lone `Clock` is named `clock`. Infrastructure types such as `Executor`
  and `MeterRegistry` have no role-alias exception.

Local variables and ordinary parameters are outside scope. Hand-written constructor parameters
that mirror a renamed field follow its name. Any external Lombok getter use must follow a
renamed field as well.

## Wiring and enforcement

Spring can use constructor parameter names to select among beans. Renames must preserve
existing qualifiers; add an explicit `@Qualifier` wherever selection would otherwise change.
ADR-0041's Lombok copyable annotations remain configured. For this bulk migration, boot the
full application against disposable PostgreSQL on base and head and compare every bean's
dependency-name set; do not substitute compilation for this wiring check.

`ArchitectureRules.INJECTED_FIELDS_NAME_THEIR_TYPES` checks production classes, including
meta-stereotypes and Lombok `@Bean` products. Since bytecode erases field initializers, `ConstructorInjectedFields`
parses repository Java source syntax with the JDK compiler API to identify the exact initializer
boundary; it fails if a scoped field has no source declaration. Its fixtures cover initialized
role-named state alongside injected fields of the same type, as well as generic forms, acronyms,
infrastructure types, values, duplicate-type disambiguation, and Optional rejection. The rule
was demonstrated red against pre-rename production classes. Named structural exceptions
are recorded in `docs/ARCHITECTURE_EXCEPTIONS.md`; no grandfathered name allowance exists.

HTTP request/response records and OpenAPI remain unchanged. The normal build gates compile,
unit tests, ArchUnit, Spotless, Error Prone and NullAway; the one before/after context comparison
is the explicitly approved extra wiring check for this migration.
