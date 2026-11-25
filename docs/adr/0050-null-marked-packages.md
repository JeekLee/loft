# ADR-0050: Null-marked packages

## Status

Accepted — 2026-11-25 (option B).

## Context

NullAway previously checked all `com.jeeklee.loft` production code through
`AnnotatedPackages`, so a missing package-info did not fail compilation. An audit found
74 production packages without their own nullness default. IntelliJ and other JSpecify
consumers need the default declared in source; a package annotation does not cover subpackages.

## Decision

Keep `@NullMarked` in each production package under `com.jeeklee.loft`, using
`package-info.java` with an `org.jspecify.annotations.NullMarked` import. Add the file
whenever introducing a package across contexts, shared or runnable modules.

`ArchitectureRules.PACKAGES_ARE_NULL_MARKED`, run by `ArchitectureTest`, requires each
imported production package to contain a `package-info` class annotated with JSpecify
`@NullMarked`. The production importer retains annotated package-info classes and excludes
tests and test fixtures. Self-tests cover missing defaults, a marked parent with an
unmarked child, a package-info carrying another annotation, a compliant package and the
protocol exclusion. A real-file deletion also proves the production rule fails.

`ArchitectureTest.productionSourcePackagesAreNullMarked` also walks production Java
source directories, including package-info-only packages that javac would otherwise
omit from bytecode when unannotated. It requires an actual `@NullMarked` annotation
(outside comments) in each descriptor. Gradle declares these sources as test inputs,
so changing an otherwise invisible descriptor reruns the check.

Generated `com.jeeklee.loft.protocol..` is excluded: protobuf owns those sources.
Generated QueryDSL sources remain build output in handwritten infrastructure packages;
no generated sources are edited. Rule boundaries are recorded in
[ARCHITECTURE_EXCEPTIONS](../ARCHITECTURE_EXCEPTIONS.md).

## NullAway mode

Switch eligibility is evaluated with forced full production compilation before and after
replacing `AnnotatedPackages=com.jeeklee.loft` with `OnlyNullMarked=true`. Keep
`UnannotatedSubPackages=com.jeeklee.loft.protocol` and test compilation OFF.
The mode is accepted only with identical warning/error diagnostics and zero new errors.

Selected `OnlyNullMarked=true` and removed `AnnotatedPackages`. Both forced full
compilations completed successfully across 49 production compile tasks with 74 warnings,
zero errors and 18 compiler notes; the warning/error/note diagnostics were identical.
This keys NullAway coverage on the same explicit defaults that IDEs consume.

## Consequences

IDEs and compiler tooling share explicit source defaults. The architecture test prevents
coverage silently shrinking when a package is added; package-info is part of that package,
not a substitute for annotating children. NullAway remains disabled for test compilation.
