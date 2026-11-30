# ADR-0051: Name-based integration events over a PostgreSQL outbox

- Status: Accepted
- Date: 2026-11-27

## Decision

`api` is **the only module a bounded context exposes to the outside**. It owns inbound REST,
WebSocket, integration-event listeners and internal-call interfaces. Outbound adapters belong in
infra. This extends ADR-0045; `api.event` is the reserved location for consumer records/listeners.
All realtime and identity-deletion consumers now live in their owning BC APIs.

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
know consumers. Stage wiring declares social presence before notification through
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

## Realtime PR 13 — durable notification facts and consumer groups

Decision 10 moves the eleven DB-backed notification writers out of the producer transaction.
Social and studio explicitly publish through their own app `IntegrationEvents` ports; their infra
adapters write the outbox with MANDATORY propagation. Notification API owns independent subset
records, calls its own app, and joins the delivery transaction. A notification failure now retries
without rolling back the original social/studio operation. No submitted/allocated/returned notification
is invented: only the base notifications in the catalog below are produced.

`@IntegrationEventListener.group` is an optional stable durable ordering domain. Each named handler
still has a globally unique consumer ID and a single name/version; several such subscriptions share
one group. Duplicate consumer IDs, duplicate name subscriptions within a group, and reassignment of a
persisted ID's name or group fail registration. The V39 migration adds nullable `ordering_group` to
the existing consumer table plus a unique partial group/name index. Existing consumers default to NULL
and retain exactly their previous per-consumer FIFO. Group IDs do not reuse consumer-ID identity.

Claim and blocked-backlog queries compare the group as well as the individual consumer: for one key,
every smaller sequence in that group must be COMPLETED before any later named handler is claimed.
PENDING, IN_FLIGHT, RETRY and FAILED predecessors all block only that key. A successor does not spend
attempts waiting for its predecessor; unrelated keys and consumers continue. Receipts, leases, fencing,
atomic handler/completion transactions, retry defaults and audited redelivery are unchanged. Group
membership spans only deliveries actually present, so unrelated names sharing a key introduce no gap.
This was chosen over a notification-owned sequence cursor: keys sequence all names, including names
notification might not consume, and retry-until-predecessor could exhaust twelve attempts.

All consumers below have group `notification.business`, schema version 1. Types: s=string, u=UUID,
t=ISO Instant, i=int, b=boolean, []=array; producer records live only in producer infra/app.

| Fact | Producer JSON fields | Ordering key | Consumer ID suffix after `notification.` |
|---|---|---|---|
| social.friend-request-sent | requesterId:u, addresseeId:u, requestCreatedAt:t | social:friendships | friend-request-sent |
| social.friend-request-accepted | requesterId:u, addresseeId:u, friendshipCreatedAt:t | social:friendships | friend-request-accepted |
| social.friend-request-closed | requesterId:u, addresseeId:u, requestCreatedAt:t, outcome:s | social:friendships | friend-request-closed |
| social.friendship-ended | aId:u, bId:u | social:friendships | friendship-ended |
| social.message-sent | messageId:s, conversationId:s, senderId:u, recipientId:u, preview:s, sentAt:t | conversation:conversationId | message-sent |
| social.conversation-read | conversationId:s, readerId:u, counterpartId:u, upToMessageId:s, readToLatest:b | conversation:conversationId | conversation-read |
| social.messages-redacted | messageIds:[s], recipientIds:[u], actorIds:[u], preview:s | NULL (redaction markers) | messages-redacted |
| social.messages-forgotten | userId:u | social:forgotten:userId | messages-forgotten |
| studio.application-approved | applicationId:s, applicantId:s, studioId:s, name:s, floor:i, slot:i | studio:decisions:applicantId | application-approved |
| studio.application-rejected | applicationId:s, applicantId:s, name:s, reason:s | studio:decisions:applicantId | application-rejected |
| studio.revoked | studioId:s, ownerId:s, name:s, floor:i, slot:i, reason:s | studio:decisions:ownerId | studio-revoked |

The existing social mutation lock is global; its durable friendship stream keeps that same order.
Studio results use one owner stream so approval and revocation cannot overtake each other on unrelated
application/allocation keys. A redaction retains the original multi-conversation ID/recipient batch,
preserving the single after-commit push containing all changed items for each recipient. It is unordered:
notification stores per-message neutral-preview markers before changing existing rows, and every later
send checks those markers under the same actor/recipient locks. Thus redact-before-send and send-before-
redact converge without splitting the base push. Markers retain only message IDs and the generic neutral
replacement, never the original text. They survive as long as arbitrarily old retained FAILED facts can
be replayed. No callback retries are needed for missing predecessors and no sequence cursor is used.

The delivery receipt prevents a replay from incrementing a message aggregate twice. Existing business
dedupe keys still protect friend/studio creation. Publication time drives notification creation IDs and
timestamps, message inbox-age decisions and conversation read timestamps, rather than delivery lag.
V40 adds permanent deleted-user fences. Notification-local user locks use shared `PgAdvisoryLocks`
with the `NOTIFICATION_USER` namespace and computed-key ordering; deletion and durable writers take
the same locks. Late facts cannot recreate a deleted recipient's inbox or restore a deleted actor's
message preview. Redaction also takes actor locks and excludes deleted actors.

Explicit notification-ID reads take the recipient fence too. Their UPDATE captures `read_xid` and
`read_snapshot=pg_current_snapshot()` inside the actual reader transaction (V43). V42 records
`producer_xid=pg_current_xact_id()` and `producer_snapshot=pg_current_snapshot()` by outbox INSERT
defaults, in the producer transaction. These native xid8/pg_snapshot values travel as optional text
metadata on DeliveryContext; its old two-argument constructor and singleton consumers are unchanged.
No signed Java long conversion, publication timestamp, elapsed time or delivery clock decides visibility.

Delayed message delivery merges into a retained read aggregate only when
`pg_visible_in_snapshot(producer_xid,read_snapshot)` says that producer was already committed for
the reader. If publication T1 is uncommitted while the explicit read completes at T2 and producer
commit follows at T3, it is not visible: m2 starts a new unread row, exactly as the base BEFORE_COMMIT
writer. Committed-before-read delivery retains the original read ID/count and zero unread effect.
The earliest eligible boundary is selected by reader-transaction visibility between snapshots,
not by comparing clocks; the producer's own reader transaction is not treated as already committed.
V41's message_started_at remains for compatibility, but is not a commit-order predicate.

Conversation-read facts also carry the original producer snapshot and xid. An overtaken earlier
read restores its boundary only if that producer was committed in the existing boundary's snapshot;
an open producer whose read commits later cannot backdate a completed explicit read. An aggregate's
message_producer_xid determines whether it existed in that logical source read (including own prior
facts, whose order is already guaranteed by the delivery group). Updates preserve locked read state;
receipts still prevent duplicate increments. A trigger captures snapshots for older SQL that updates
only read_at, and message birth xid defaults preserve older inserts. Old pre-migration read snapshots
are never fabricated from timestamps.

V43 takes table locks to stabilize the cutover and refuses any unfinished message-sent/conversation-read
delivery. Before upgrading an earlier candidate image, quiesce producers **and explicit notification
reads**, then drain these deliveries with compatible consumers. This includes rows written before
V42 without producer metadata and rows whose reads predate snapshot capture. Never backfill an old
event with the migration xid, delete pending rows, or guess its visibility. If the guard refuses,
the old image can still boot on V42 and drain the retained backlog before migration is retried.
Production before PR 13 has no such named message facts. Historical notification births with NULL
xid predate the locked V43 barrier; new inserts have real transaction identities. New read snapshots
and nullable additive columns leave the previous image's existing SQL valid.

Decision 11's stage best-effort transport, social prerequisite, epoch checks, boot sweep, suppression,
throttle and pushes stay in place. Stage start/repoint records the current friendship's persisted
createdAt as `perform_friendship_started_at` (V41), through the social internal query contract. The
stage transaction takes notification-user fences for its audience, then checks current friendship
membership/generation before inserting/repointing. Ending delivery takes the same fences: no current
friendship means end every live item between the pair; a renewed friendship preserves only alerts
tagged with its generation and ends old/unknown generations. This also ends a stage that saw the old
MVCC friendship during an uncommitted unfriend, regardless of when its alert was inserted. Repointing
updates the relationship generation even when throttling retains the notification ID. The old V40
`perform_changed_at` column is retained for schema compatibility but is no longer consulted or updated.
No publication-time-versus-alert-time predicate is used. These fields change no public payload. NotificationChanges
still coalesces within its own transaction and emits the same full DTO/unread push after its commit.

### PR 13 cutover and rollback

Deploy producers and consumers together. Quiesce every producer of these mutations, including
identity-deletion cleanup and studio invitation takedown as well as direct social/studio routes, finish old-image producer
transactions, then route those mutations to the new image with its registered group consumers; do not
mix legacy in-transaction readers/writers with pending new durable facts. Outbox publication and business
work commit together, so an accepted new request always has retained delivery work. Resume admission
only after group registration and outbox health are good. No historical fact backfill is needed.

Before rolling back, quiesce those mutations again and keep the new image running until its group has
zero non-COMPLETED deliveries and all delivery workers/after-commit pushes finish. Check:

```sql
SELECT d.consumer_id, d.status, count(*)
FROM loft.integration_event_delivery d
JOIN loft.integration_event_consumer c USING (consumer_id)
WHERE c.ordering_group = 'notification.business' AND d.status <> 'COMPLETED'
GROUP BY d.consumer_id, d.status;
```

Any result blocks rollback. Repair failures while compatible consumers still run; use the existing
audited `EventStore.redeliver(eventId, consumerId, actor, reason)` for retained FAILED heads. Never skip,
mark complete by hand, TRUNCATE, or delete unprocessed rows. Recheck the empty backlog under quiescence,
then start the older image and resume its legacy writers. Retain V39/V40/V41/V42/V43, registrations, receipts,
tombstones, redaction markers and sequence rows: both migrations are additive and old SQL remains valid. The older image
does not know the new handlers and would mark retained unfinished deliveries UNRESOLVED_CONSUMER;
therefore an emergency rollback with pending work requires a compatible consumer image to drain it,
not deletion of the rows. A rollback is not safe merely because an HTTP response succeeded.

## First producer: identity account deletion

Identity's `AccountService.delete` explicitly calls its app-owned `IntegrationEvents` port in
the existing deletion transaction. Identity infra serializes the producer-owned `AccountDeleted`
record and invokes durable `publish`: `identity.account-deleted`, version 1, JSON
`userId: string, deletedAt: long` (epoch milliseconds), ordering key `user:<userId>`.
The v1 fact retains its original userId/deletedAt schema; JWT authVersion is not added to this fact.
ProfileEvents converts internal profile changes to synchronous name/JSON facts consumed by world API.

The first and only new consumer is `identity.socket-account-deleted` in identity API's `event`
package, with its own `AccountDeleted(String userId)` subset record. It revokes sockets through
identity's app-owned `SocketLogins` port, implemented in identity infra with support/realtime.
Repeated delivery and missing/already-closed sockets are harmless. The old deletion socket
listener is removed; the old `UserDeletedEvent` remains producer-internal. Its ten former infrastructure cleanup consumers now use synchronous name/JSON API adapters with their base phases and behavior preserved. No cleanup consumes both legacy and durable paths.

The supervisor explicitly accepted one timing change: deletion-driven socket closure now waits
for outbox dispatch after commit (normally immediate wakeup, roughly 250 ms poll fallback).
Logout closes immediately after family revocation (JWT J2; ADR-0053). JWT handshake, registration recheck, token expiry and family revocation now follow ADR-0053; deletion closure retains 4401/unauthenticated. Tests that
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
tabs. Stage prerequisites, boot sweep and grace stay unchanged. DB-backed business writers use the durable notification.business delivery group described above.


## Realtime PR 12 — synchronous legacy deletion catalog

| Fact | Producer bridge / phase | Consumers |
|---|---|---|
| identity.user-deleting v1 `{userId:string}` | identity-api ProfileEvents.deleting; BEFORE_COMMIT, default order, no fallback | studio.owner-deleting |
| identity.user-deleted v1 `{userId:string}` | unchanged ProfileEvents.deleted; AFTER_COMMIT, order 0, no fallback | unchanged world.user-deleted → voice.user-deleted |
| identity.user-deleted-before-sessions v1 `{userId:string}` | ProfileEvents.beforeSessions; AFTER_COMMIT, MAX-2, no fallback | bulletin.user-deleted |
| identity.user-deleted-cleanup v1 `{userId:string}` | ProfileEvents.cleanup; AFTER_COMMIT, default order, no fallback | notification.user-deleted → social.blocks-deleted → social.messages-deleted → social.account-deleted → studio.application-deleted → studio.events-owner-deleted → studio.member-deleted → track.user-deleted |

These are synchronous name/JSON bridges, not outbox subscriptions. The pre-session completion bridge (MAX-2) preserves bulletin before session revocation (MAX-1), followed by the other eight cleanups (MAX). The before-commit consumer propagates its original failure and rolls back identity deletion; after-completion consumers are invoked independently through Spring completion isolation, preserving original exceptions and Spring logging. Application cleanup code retains transaction boundaries and catches/log categories; no new retry/idempotency policy is introduced. Runnable contract discovery covers all consumer records and an exact ten-entry manifest prevents silent inventory changes. This baseline behavior supersedes the historical 43-listener count and any durable-cleanup interpretation of the migration plan.

## Final boundary cleanup (PR 14)

The synchronous producer bridges are ProfileEvents, BlockEvents, DirectoryEvents,
AnnouncementEvents and AudienceEvents. These names replace Legacy-prefixed Java class names
only; every fact name, schema version, consumer ID, transaction phase, fallback flag and
ordering prerequisite is unchanged. support/event names its original-exception path
publishWithOriginalFailure / publishAfterCompletionWithOriginalFailure and
invokeWithOriginalFailure; completion isolation and Spring logging remain the same.
These paths deliberately remain synchronous and non-durable. No historical replay, stage
journal, retry change or deletion-job policy is introduced. Runnable has wiring only;
consumer registration and unique required runtime ports are checked at full-context startup
in the unit gate, alongside the existing contract manifest and duplicate registration tests.
