# ADR-0038: Declarative PostgreSQL advisory locks

Status: Accepted (PR 1, 2026-11-24). Transaction facades will extend this decision in PR 2/3.

## Decision

`shared:kernel` contains only the JDK annotation `shared.lock.AdvisoryLock` and `LockNamespace`.
`shared:setting:database` depends on kernel and owns `shared.setting.database.lock`:
`AdvisoryLockAspect`, `PgAdvisoryLocks`, and explicit interceptor ordering configuration.
These are technical infrastructure, like shared storage, never application dependencies.
Spring/SpEL stay out of kernel. Java conventions compile all methods with `-parameters`.

Public Spring bean methods declare `@Transactional` and
`@AdvisoryLock(namespace = ..., key = "#parameter.value()")` (SpEL).
Transaction advice order is `LOWEST_PRECEDENCE - 1`, lock advice is `LOWEST_PRECEDENCE`:
transaction begins → lock → method → commit/rollback. Both annotation and programmatic paths
fail fast without an actual transaction; neither creates a transaction or unlocks explicitly.
PostgreSQL releases locks on commit/rollback, including when the annotated method has already returned.
Self-invocation bypasses advice; call an injected bean through its proxy.
There is no Redis, lease, timeout or implicit REQUIRES_NEW behavior.

## Key scheme and sites

Every key is the signed bigint `hashtextextended(namespace || ":" || key, 0)` computed by PostgreSQL.
Namespaces: `upload-owner`, `social`, `block`, `message-user`, `studio-event`.
Social uses the literal `global` for all eight previously globally serialized mutations.
Block add/remove use the blocker UUID; the annotation acquires before validation/member lookup,
slightly extending the hold in the same transaction. Block → social order stays unchanged.
Upload owner UUID locks remain programmatic until PR 2. Message users use their UUID strings;
studio events preserve their existing client/owner/venue key strings.

`PgAdvisoryLocks.lockAll` computes distinct hashes first and acquires them in ascending signed
bigint order, never UUID/input order. This is the ADR-0030 message advisory level order;
conversation → message → participant row lock levels remain unchanged. Hash collisions only
serialize extra work, never bypass exclusion. Namespaces separate logical resources; a hash
collision can conservatively serialize two namespaces too.
Studio-event client → owner (conditional) → venue order and each programmatic call position
are unchanged. Upload retains journal → PUT → upload lock → liveness/quota → insert/flush →
library owner row lock → LibraryTrack → claim. Library owner row locking is out of scope.

All sites switch together in one deployment on the single instance: old/new schemes must not
coexist during a rolling deployment. No API, OpenAPI, migration or schema changes.

## Enforcement and proof

ArchUnit requires public transactional bean methods for the annotation and forbids advisory
SQL constant pools outside PgAdvisoryLocks. Kernel classpath checks remain in place.
PostgreSQL integration tests prove named SpEL parameters match programmatic keys, fail-fast
without a transaction, same-key blocking until commit/rollback after method return, different
keys/namespaces proceeding, and reversed multi-key calls completing without deadlock.
Existing upload/social/block/message/studio-event concurrency tests remain unchanged.

## PR 2 handoff

Extract short upload database steps into injected `UploadTrackTransactions` bean methods,
retaining existing propagation, boundaries and cleanup. Add `@AdvisoryLock(namespace =
LockNamespace.UPLOAD_OWNER, key = "#owner.value()")` to public transactional methods whose
owner parameter is named `owner`, replacing `lockOwner` there. Keep journal and PUT ahead
of those calls and library owner row locking inside/after the upload lock. Do not self-invoke.
PR 1 deliberately leaves all TransactionTemplate/TransactionOperations usage unchanged.
