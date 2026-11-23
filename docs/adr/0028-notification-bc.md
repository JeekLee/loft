# ADR-0028: Notification bounded context and atomic event ingestion

- Status: Accepted; launched in code 2026-11-12 (deployment recorded separately); superseded in part by [ADR-0029](0029-legacy-studio-result-delivery-removed.md)
- Partly superseded by [ADR-0033](0033-social-absorbs-message-and-blocks.md) (social ownership and dependency edges; earlier policy decisions remain in force).
- References: ADR-0003, ADR-0011, M20 rulings R1–R11, R17

## Context

Allocation results lived in studio_notice while friend requests depended on polling. An inbox has its own identity, deduplication, read state, delivery and retention lifecycle. It belongs to a notification BC with four ADR-0011 modules, rather than to studio or the realtime composition root.

## Decision

Business BCs only publish their own application events inside their business transaction. They never call notification to send a message. Notification infrastructure consumes studio events with BEFORE_COMMIT and inserts into the producer's transaction. Event contracts contain recipient, studio name, floor/slot when applicable, reason and legacy notice ID; notification never reads studio tables. Rejected applications have no allocated floor or slot.

Legacy acknowledgement sync is one-way: studio publishes `StudioNoticeAcknowledged`, notification marks the recipient’s matching `studio-notice:<noticeId>` read BEFORE_COMMIT and pushes after commit, while inbox reads leave legacy acknowledgements unchanged to keep notification downstream and avoid a cyclic BC dependency (R26).

`notification.dedupe_key` is unique. Atomic `ON CONFLICT (dedupe_key) DO NOTHING` makes repeated events and migration/live overlap harmless. Studio uses `studio-notice:<noticeId>`; social uses `friend-request:<requester>:<addressee>:<request created_at epoch microseconds>` and `friend-accepted:<requester>:<addressee>:<friendship created_at epoch microseconds>`.

NotificationChanges registers one synchronization per transaction. It collects item IDs by recipient and, only after commit, opens a fresh read transaction to resolve upserted views and the unread count. One push per recipient includes every created item; mark-read atomically returns only the owned IDs whose read_at changed and pushes those fresh read=true items plus the count (R21). Already-read, foreign and unknown IDs are excluded; a request that changes nothing still sends a count-only push. Per-recipient bounded lock stripes serialize the entire after-commit fresh read through enqueue, without locking producer commits. The realtime adapter calls outbound().toUser directly, seq 0, including unjoined tabs. No outbox is introduced (ADR-0003): inbox storage is atomic with the business write, and clients refetch REST on load/reconnect to recover missed push. Push failure cannot roll back committed business data.

M20 launched in code 2026-11-12: `loft.features.notifications` defaults true (`LOFT_FEATURES_NOTIFICATIONS`), paired with production compose and the Docker web build `VITE_FEATURE_NOTIFICATIONS=true`; dev/e2e/IT remain enabled. Deployment is recorded separately. Explicit false remains the application escape hatch; disabling requires paired web/server image rebuilds and matching deploy preflight, runtime report, bundle and smoke expectations. Deploy rejects explicit false/empty/invalid overrides; rollback tolerates only absent notifications flags in pre-M20 images. The notifications flag gates REST (404) and push only. Storage runs with either setting. This release studio also writes studio_notice and continues its deprecated StudioNotice push and ack API. Migration copies only unacked results newer than 30 days using the same dedupe key, without deleting or modifying legacy rows. Turning the flag off after launch is supported; legacy cards may reappear even if already read in the inbox. The compatibility path is removed one release after launch.

Reads and unread counts include only items newer than 30 days. Daily cleanup deletes at most 500 rows per short REQUIRES_NEW transaction, at most 200 batches per run, using an injected Clock and SKIP LOCKED. The created_at index supports cleanup. Reads order by created_at then id descending; a before ID is scoped to the current recipient.

Names are never persisted in payloads. A batched identity port resolves current names and tags on reads/push; deleted actors retain their user ID with null displayName and tag. Foreign and unknown IDs in mark-read are silently ignored; cursor errors reveal neither. Identity account deletion triggers an AFTER_COMMIT cleanup in a new transaction that deletes only that user's inbox.

## Consequences

A notification insert failure rolls back the producer action. This intentionally couples availability so an approved studio can never commit without its stored notification; integration tests force an insert constraint failure to verify it. Inserts stay local and trivial. HTTP remains the recovery source for offline delivery and process crashes. The additive migration permits code rollback without restoring a backup because legacy data remains intact. Multi-instance or external durable consumers would require revisiting ADR-0003.

R23: `GET /api/me/notifications?filter=unread-studio` is a separate oldest-first unread studio card feed within 30 days, capped at 50 with a warning and no cursor; it rejects paging parameters and uses the existing partial unread index so newer friend items cannot hide allocation results.

## Social lifecycle addendum (S2)

Social publishes `FriendRequestSent(requester, addressee, requestCreatedAt)`, `FriendRequestAccepted(requester, addressee, friendshipCreatedAt)` and `FriendRequestClosed(requester, addressee, requestCreatedAt, outcome)` inside its mutation transaction. The notification adapter consumes them BEFORE_COMMIT: sent creates a PENDING received item for the addressee, accepted creates an accepted item for the original requester, and closed updates only the addressee's matching PENDING item to ACCEPTED, DECLINED or CANCELLED. Duplicate closes and missing items (old requests or an already deleted inbox) do nothing. Updates preserve read state and use the same coalesced after-commit delivery as creation.

Accept and mutual auto-accept close pending requests; decline closes only for the recipient; cancel, synchronous block cleanup and account-deletion `forget` close pending requests as CANCELLED. Existing FriendsChanged hints remain unchanged. Declined rows remain private: repeated send publishes nothing; only explicit cancel followed by a new send creates a fresh item (R20). Social request/friendship event times are truncated to PostgreSQL microsecond precision before persistence, so later closes reconstruct the exact dedupe key. Storage remains active with the notification flag off.
