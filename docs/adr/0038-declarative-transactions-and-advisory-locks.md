# ADR-0038: Declarative PostgreSQL advisory locks

Status: Accepted and complete (PR 1–3, 2026-11-24).

## Decision

`shared:kernel` contains only the JDK annotation `shared.lock.AdvisoryLock` and `LockNamespace`.
`shared:support:concurrency` depends on database/kernel and owns `shared.support.concurrency`:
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
Upload owner UUID locks are annotations on `UploadTrackTransactions` write steps. Message users use their UUID strings;
studio events preserve their existing client/owner/venue key strings.

`PgAdvisoryLocks.lockAll` computes distinct hashes first and acquires them in ascending signed
bigint order, never UUID/input order. This is the ADR-0030 message advisory level order;
conversation → message → participant row lock levels remain unchanged. Hash collisions only
serialize extra work, never bypass exclusion. Namespaces separate logical resources; a hash
collision can conservatively serialize two namespaces too.
Studio-event client → owner (conditional) → venue order and each programmatic call position
are unchanged. Upload retains journal → PUT → upload lock → quota → liveness in repository add/update → insert/flush →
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

## Facades and transaction steps (PR 2)

An orchestration facade calls an injected `<X>Transactions` Spring bean in its own BC's
`application.service` package. Each public step is one `@Transactional` method with the
original propagation, read-only flag and boundary. Steps contain that transaction's business
rules and use repositories/ports; they are application services, not repositories. Only the
same BC's `application.service..` may reference them (ArchUnit). No self-invocation of advice.
Simple use cases that already fit a single transaction retain their annotated `*Service` methods.

`TrackService` orchestrates staging, probing, independent journal commits, PUT and cleanup.
`UploadTrackTransactions` has seven REQUIRES_NEW steps: record, upload, update, replaceCover,
delete, deleteAllOf and failed-write discard. The five owner mutations acquire UPLOAD_OWNER
before their original body; journal/discard do not. Quota precedes account liveness, which
remains inside repository add/update, preserving the actual code order (the initial plan's
liveness-before-quota shorthand was corrected). Library owner row locks and flushes remain
in the repository, before LibraryTrack insertion and claim. Cover claim remains after update
and removal queueing. Failed PUT, claim, quota and deleted-account cleanup stay unchanged;
immediate object removals remain after transaction completion.

`StudioDoorTransactions` has five REQUIRED steps: plate, intro, put, remove and removeAsAdmin.
Validation stays in the facade; photo PUT, rollback synchronization, old-photo queueing,
save/event and confirmation stay inside the put transaction. Read/cache and lifecycle cleanup
retain their original boundaries. `StudioDesignService` retains its synchronized monitor
around the two REQUIRED calls to `StudioDesignTransactions`, including commit callbacks
that update cooldown state. `StudioAllocationTransactions.lock` is REQUIRED after ownership
precheck and password hashing; other allocation methods keep their existing annotations.

## Remaining transaction steps (PR 3)

Retention facades keep their loops, one clock cutoff, 500-row batches and 200-batch cap.
`MessageRetentionTransactions` purges messages then conversations; `NotificationRetentionTransactions`,
`StudioEventRetentionTransactions` and `StudioAnnouncementRetentionTransactions` purge one batch each.
Every batch is REQUIRES_NEW: a failed batch rolls back while earlier commits remain, and existing
logging and exception propagation stay in the facade.

`MessageChangesTransactions.deliver` and `NotificationChangesTransactions.deliver` are REQUIRES_NEW,
read-only steps. Their facades still collect changes in transaction synchronization and acquire
the same striped delivery lock after the producer commit, before calling the proxy. Reads and
push enqueueing remain inside that transaction and lock; exception handling and logging are unchanged.

`StudioEventInvitationTransactions.deliver` is REQUIRES_NEW per distinct recipient. The facade
validates the title before its loop; each transaction keeps programmatic `lockUsers`, policy,
idempotency, append, events and change registration in the original order. Earlier recipient
commits survive a later failure; an exception still stops the loop. Redaction remains REQUIRED.

`PlaybackChannelTransactions.apply` and `read` run the engine's existing generic callback as
REQUIRES_NEW (read is read-only). The engine acquires its channel slot lock before calling the
proxy, including close/delete, and holds it through commit and subsequent memory installation,
timer rearm and publication. No database transaction acquires a slot lock. Clock reads, row locks,
timeline calculation, save and boost calculation retain their exact positions inside the callback;
memory changes and publication remain after commit. Upload reference reads remain REQUIRES_NEW,
read-only. Reconciler page reads use the separate REQUIRED, read-only `studioChannelsAfter` step;
studio lookups and queue clears stay after that page transaction finishes.

ArchUnit forbids dependencies on TransactionTemplate, TransactionOperations and
PlatformTransactionManager throughout BC application packages (the app modules). A negative
fixture proves that each forbidden type fails the rule; infrastructure and test transaction
plumbing remain permitted. The same-BC service access rule applies to every new step bean.


## Shared layout update (2026-11-25)

[ADR-0043](0043-shared-layout-setting-vs-support.md) places storage in `:shared:setting:storage`
and advisory-lock implementation in `:shared:support:concurrency`. Kernel declarations and all behavior stay unchanged.
