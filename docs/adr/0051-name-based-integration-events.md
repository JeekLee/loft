# ADR-0051: Name-based integration events over a PostgreSQL outbox

- Status: Accepted
- Date: 2026-11-27

## Decision

`api` is **the only module a bounded context exposes to the outside**. It owns inbound REST,
WebSocket, integration-event listeners and internal-call interfaces. Outbound adapters belong in
infra. This extends ADR-0045; `api.event` is the reserved location for consumer records/listeners.
Existing listeners are not moved by this ADR's first implementation.

Cross-context events are producer-owned facts, identified by name and schema version and carried
as JSON objects. Producer record classes stay internal. Each consumer declares an independent
record containing only the fields it needs, in its own API. Unknown JSON fields are ignored;
missing or null required values, incompatible scalars, enum values and integer overflow fail.
No events module or cross-context production compile dependency is introduced. The application
publishes explicitly through its own `IntegrationEvents` port; infra implements that port using
`:shared:support:event`. App never depends on this support module.

## Durable delivery

The shared module depends on kernel and setting/database, Spring/JDBC/Jackson and observability
APIs. It has no BC, protocol or realtime dependency. BC API and infra modules and runnable may
consume it. The runnable includes its runtime infrastructure and test-only contract checker.
It uses the existing datasource and transaction manager and the global Flyway history (V37).

`IntegrationEventPublisher.publish` and `publishAll` require an existing transaction with
MANDATORY propagation. Validation, sequence allocation, event and fanout rows participate in
the business transaction. Zero consumers is a publish error; zero registered consumers at boot
is harmless. Listener IDs are explicit persistent IDs, globally unique. Names and versions
are declared by annotations; positive registered versions are supported, all other versions
fail durable publish. Consumer IDs may not be reassigned to another name. New consumers receive
new publications only. Removed consumers or unsupported retained schema versions become FAILED and affect readiness;
they are not silently discarded or retired.

Ordering keys are optional. A transactional PostgreSQL upsert assigns a sequence across all
event names and holds its key row until commit. `publishAll` sorts key acquisition; callers
publishing multiple keys must use it (or use ascending keys) and retry their **entire business
transaction** on deadlock/serialization failure. Retrying only the outbox inside an aborted
MANDATORY transaction cannot safely retry the business work.

After commit only wakes a dispatcher; a 250 ms poll repairs missed wakeups. Short claims use
FOR UPDATE SKIP LOCKED, an expiring lease and a random fencing token. A bounded number of
listeners run independently. A listener gets its own REQUIRES_NEW transaction, locks and
checks its delivery token, extends the lease, inserts a unique receipt, calls the consumer
and marks COMPLETED atomically. The delivery row lock is the execution gate and remains held
through commit: recovery skips a live locked handler even after its lease expires. Same
(consumer, key) claims wait for every smaller sequence to complete; FAILED blocks that key.
Other consumers/keys can progress. Application database work must join this transaction;
REQUIRES_NEW/other datasource and network side effects are not an atomic participant. External
effects should store a local job keyed by eventId and execute it separately.

Failures roll back work and receipt, then record retry in a separate short transaction.
Defaults are full-jitter exponential backoff with a 1 second ceiling initially, capped at
5 minutes, and FAILED after 12 attempts. Lease crash recovery retains identity. Delivery is
at least once, not exactly once for external effects. Internal `EventStore.redeliver` resets
only a retained FAILED delivery with the same event/consumer ID and a matching registered handler, and requires an actor/reason
written to a separate audit table. There is no endpoint and no skip operation.

## Best effort and contracts

`publishBestEffort` writes no database row or receipt. Inside a transaction it enqueues only
after commit; rollback drops it. A global memory bound covers running events and per-key FIFO
queues. A bounded executor preserves FIFO for a key, and retries only within this process.
Listener `after` prerequisites form a validated same-name/version DAG. Handler completion,
rather than enqueue, releases a dependent. Failed prerequisites prevent dependent invocation
and count drops. Restart does not replay events or past-epoch stage starts. Producers do not
know consumers. Future stage wiring declares social presence before notification through
these consumer prerequisites; boot sweep and epoch/version checks remain BC responsibilities.

Test-only producer manifests supply name/version, record schema and synthetic sample. The
reusable checker compares consumer subsets recursively (including nested record/collection
types and nullable fields) and round-trips serialized samples through the actual consumer
decoder. The runnable contract test includes identity account-deleted and discovers
all production listeners; adding a listener requires a manifest. Fixtures cover positive and
negative contracts. Schema evolution starts with optional additive fields; breaking changes
need a new version, dual reads and backlog drain.

## Operations and rollback

`loft.events.*` configures polling, leases, workers/capacity/batches, backoff/attempts and
retention. Health includes pending age, FAILED/unresolved/expired leases, poll success and
best-effort queue/drop/failure counts. Poison backlog is DEGRADED; database/poller failure
or unresolved consumers is DOWN. Metrics use only name/consumer/status labels, never keys,
event IDs or payload. Failure logs contain eventId, consumer and error code only.

`loft.events.dispatcher-enabled` defaults to `true`. Generic runnable `@IntegrationTest`
contexts set it to `false`: the poller's delivery-then-event table locks can deadlock with
DatabaseCleaner's event-then-delivery TRUNCATE even with an empty outbox. Disabling it skips
consumer registration, polling, cleanup and after-commit wakeups; the health indicator reports
UNKNOWN with `dispatcherEnabled=false` without querying the database. Tests that need durable
dispatch must override the property to `true` (for example with `@TestPropertySource`);
support/event's own tests retain enabled dispatcher configuration and control its lifecycle.

Cleanup first runs after one minute, then hourly in small batches: fully completed event/delivery rows after 7 days,
receipts after 30 days only when their retained event no longer exists. FAILED and pending
events are never automatically deleted. Redelivery audit and key sequence rows are retained;
key rows are small high-water marks, avoiding sequence reuse. Payload minimization/redaction
belongs to producers and subsequent account-deletion integration; no business data is wired
in this PR. Alert on increasing oldest pending age/FAILED/blocked keys, repair the cause and
use audited redelivery. Do not clear FAILED to unblock later events automatically.

The support/event foundation PR had no business producer/consumer. Once events are wired, a rollback must retain compatible
consumers or drain pending work. No broker, business-listener migration, notification change,
protocol or HTTP contract change is included.

## First producer: identity account deletion

Identity's `AccountService.delete` explicitly calls its app-owned `IntegrationEvents` port in
the existing deletion transaction. Identity infra serializes the producer-owned `AccountDeleted`
record and invokes durable `publish`: `identity.account-deleted`, version 1, JSON
`userId: string, deletedAt: long` (epoch milliseconds), ordering key `user:<userId>`.
No authentication version exists in the session model; `authVersion` is deferred to JWT work.
Profile-changed remains on the existing typed Spring event path until the world migration.

The first and only new consumer is `identity.socket-account-deleted` in identity API's `event`
package, with its own `AccountDeleted(String userId)` subset record. It revokes sockets through
identity's app-owned `SocketLogins` port, implemented in identity infra with support/realtime.
Repeated delivery and missing/already-closed sockets are harmless. The old deletion socket
listener is removed; the old `UserDeletedEvent` remains producer-internal. PR 12 below migrates its ten infrastructure cleanup consumers to synchronous name/JSON API adapters, preserving their base phases and behavior. No cleanup consumes both legacy and durable paths.

The supervisor explicitly accepted one timing change: deletion-driven socket closure now waits
for outbox dispatch after commit (normally immediate wakeup, roughly 250 ms poll fallback).
Logout still closes immediately after HTTP session invalidation. Handshake/onboarding rules,
registration recheck, session expiry checks and 4401/unauthenticated are unchanged. Tests that
exercise deletion socket closure enable the dispatcher explicitly; integration tests are
compiled but not run under the task's execution policy. Rollback images must retain this
consumer or drain its durable backlog.

## Realtime PR 7 catalog

All contracts below are schema version 1. Stage transitions have one world app producer, one social API
presence consumer and one notification API alert consumer. Delivery is bounded, in memory, one attempt per
consumer (independent of durable retry settings), with no restart replay or stage journal. The existing
notification end consumer still retries its app call once immediately; the boot sweep remains authoritative
after a lost end. Graceful shutdown drains accepted best-effort work for at most five seconds after web shutdown
and before world runtime shutdown.

| Name | Producer JSON fields | Ordering key | Consumers and prerequisite |
| --- | --- | --- | --- |
| world.stage-began | studioId:string, itemId:string, performerId:string, stageVersion:long, worldEpoch:string, reason:string=ACCEPTED | stage:<studioId> | social.stage-began (performerId), then notification.stage-began (studioId,itemId,performerId), after=social.stage-began |
| world.stage-ended | studioId:string, itemId:string, performerId:string, stageVersion:long, worldEpoch:string, reason:string=STAGE_REMOVED | stage:<studioId> | social.stage-ended (studioId), then notification.stage-ended (itemId), after=social.stage-ended |
| social.friends-changed | users:string[], kind:string (existing FriendNotifier.Kind names) | synchronous existing after-commit caller | social.friends-push |
| social.messages-changed | user:string, change:MessagesChange (existing primitive app DTO tree) | synchronous existing per-conversation delivery lock | social.messages-push |

stageVersion increases within a fresh random worldEpoch for every accepted stage transition. The stage key
serializes starts and ends across items in the same studio; no consumer treats the version as a durable cursor.
The world currently reports all removal causes as a single accepted ENDED transition, so reason is
STAGE_REMOVED rather than inventing a more specific cause. Social/message wire payloads and enqueue timing
are unchanged. Each consumer owns its subset record; runnable discovers and checks all name/JSON contracts.

PR 7 review clarification: stage prerequisites wait for the social presence attempt to finish, on success or failure.
PerformPresenceListener catches and logs presence failures as the legacy listener did, then completes normally so
notification still runs without a presence retry. Generic uncaught prerequisite failures still suppress dependents;
that dispatcher policy is unchanged. SocialPushEvents owns the independent Friends/Message consumer records and
listeners in social.api.event; social.api.realtime retains only wire mapping and enqueue helpers.

## Realtime PR 8 catalog

These schema-version-1 facts use the synchronous in-process name/JSON path only; no durability or
transaction boundary changes. Existing directory producer and world consumer contracts stay unchanged.

| Name | Producer JSON fields | Existing dispatch | Consumer |
| --- | --- | --- | --- |
| studio.announcements-changed | studioId:string | AFTER_COMMIT, fallbackExecution=true | studio.announcements-push |
| studio.gatherings-changed | changed:boolean | StudioEventChanges afterCommit (or existing e2e hook) | studio.gatherings-push |
| studio.directory-changed | studioId:string | AFTER_COMMIT, fallbackExecution=true | world.directory-changed |
| studio.directory-closed | studioId:string | AFTER_COMMIT, fallbackExecution=true | world.directory-closed |
| studio.floor-added | floor:string | AFTER_COMMIT, fallbackExecution=true | world.floor-added |

Both client hints retain the one-second coalescing and all-open-tab audience, including unjoined tabs.
Announcement ids retain insertion order; gathering revisions restart from zero. World projection rereads,
retry/reconcile and startup readiness remain world-owned with the PR 5 behavior.

## Realtime PR 9 catalog

| Name | Producer JSON fields | Existing dispatch | Consumer |
| --- | --- | --- | --- |
| notification.view-changed | recipient:string, items:NotificationItem[], unreadCount:long | synchronous after-commit under recipient delivery lock | notification.view-push |

Schema version 1, independent consumer record in notification.api.event. This hint carries the already
read full DTO snapshot and count, preserving the base read/enqueue ordering; it does not reread the DB
or add a revision/outbox. The common registry delivers to all open recipient tabs, including unjoined
tabs. BEFORE_COMMIT business writers, stage prerequisites, boot sweep and grace stay unchanged.


## Realtime PR 12 — synchronous legacy deletion catalog

| Fact | Producer bridge / phase | Consumers |
|---|---|---|
| identity.user-deleting v1 `{userId:string}` | identity-api LegacyProfileEvents.deleting; BEFORE_COMMIT, default order, no fallback | studio.owner-deleting |
| identity.user-deleted v1 `{userId:string}` | unchanged LegacyProfileEvents.deleted; AFTER_COMMIT, order 0, no fallback | unchanged world.user-deleted → voice.user-deleted |
| identity.user-deleted-before-sessions v1 `{userId:string}` | LegacyProfileEvents.beforeSessions; AFTER_COMMIT, MAX-2, no fallback | bulletin.user-deleted |
| identity.user-deleted-cleanup v1 `{userId:string}` | LegacyProfileEvents.cleanup; AFTER_COMMIT, default order, no fallback | notification.user-deleted → social.blocks-deleted → social.messages-deleted → social.account-deleted → studio.application-deleted → studio.events-owner-deleted → studio.member-deleted → track.user-deleted |

These are synchronous name/JSON bridges, not outbox subscriptions. The pre-session completion bridge (MAX-2) preserves bulletin before session revocation (MAX-1), followed by the other eight cleanups (MAX). The before-commit consumer propagates its original failure and rolls back identity deletion; after-completion consumers are invoked independently through Spring completion isolation, preserving original exceptions and Spring logging. Application cleanup code retains transaction boundaries and catches/log categories; no new retry/idempotency policy is introduced. Runnable contract discovery covers all consumer records and an exact ten-entry manifest prevents silent inventory changes. This baseline behavior supersedes the historical 43-listener count and any durable-cleanup interpretation of the migration plan.
