# ADR-0033: Social absorbs messages and user-to-user blocking

- Partly superseded by [ADR-0034](0034-studio-absorbs-gathering.md): hall events removed; studio owns StudioEvent and partners with social through ports. Earlier policy and wire contracts remain in force.
- Status: Accepted (2026-11-23)
- References: ADR-0011, ADR-0024, ADR-0028, ADR-0030, ADR-0032

## Context

Social describes how users connect, talk and keep distance. Friends, requests, private conversations and
user-to-user blocking belong to that scope. Their policies already depend on each other: a block removes a
friendship and pending requests, and sending a message checks current friendship, blocks and receive settings.
Keeping these operations in separate social, message and moderation contexts created ports and adapters that
only crossed an ownership boundary inside this scope.

Moderation has a different responsibility: receiving reports and supporting administrator report review.
It retains the evidence snapshot supplied with a report, including a reported message, independently of the
original content's lifetime. Personal mute is a browser-only choice stored in localStorage; it has no server
model, port or table to move.

## Decision

Keep the existing `social-{domain,app,infra,api}` modules and absorb the entire message BC and user-to-user
blocking from moderation. Delete the four message modules. Moderation retains reports and administrator
report review. Studio bans and room administration remain in studio; notification retains inbox items and
their read state, deduplication and retention.

Social owns friend requests, symmetric friendships, request settings, `Block`, `Conversation`, `Message`,
participant read cursors, `ReceiveSetting`, `MessagePolicy`, message retention and their account-deletion cleanup.
Domain models stay under `social.domain.model.<aggregate>` and `domain.model.common`. Use one social `UserId`
with the existing string factory and message's non-null UUID guard. Message persistence moves together into
`social.infrastructure.persistence.message`; block persistence is in `.block`. `SocialJpaConfig` scans both
subpackages. `SocialApiGroupConfig` includes the message nullable-reference corrections.

### Dependencies and ports

The final external edges are `social → identity, studio, moderation`, `notification → identity, studio,
social, playback`, and `gathering → identity, studio, social`. Moderation knows identity and studio, and does
not read social tables. The social → moderation edge now files message reports through `MessageReports` and
`ModerationMessageReports`, rather than querying blocks. Notification and gathering use social-app for message
events and invitation delivery/redaction. The runnable realtime adapters also use social-app.

Remove `SocialBlocks`, `ModerationSocialBlocks` and `SocialBlockCleanup`; replace `MessageBlocks`,
`MessageFriendships`, `SocialMessageBlocks` and `SocialMessageFriendships` with local `BlockDao` and
`FriendshipQueries` calls. The directional block reads stay separate so MSG-006 (I blocked them) remains
distinct from MSG-004 (they blocked me or receive from nobody). Merge the mirror user ID and duplicate JPA/OpenAPI
configuration. The PR4 follow-up consolidates message identity reads into `SocialMembers`: an onboarded-only nickname read avoids avatar resolution, and port-level `InvalidHandle` is mapped by each service to its existing MSG-010 or social error code.

### Transactions and events

`BlockService.block` inserts the block, directly invokes `SocialService.blocked`, then publishes `UserBlocked`.
The call joins the same transaction, preserving block lock → social lock → notification row ordering. A rollback
restores the block, friendship, pending requests and notification writes together. This replaces the synchronous
intra-BC event listener without changing atomicity.

Cross-boundary events remain events. World consumes `UserBlocked`/`UserUnblocked` AFTER_COMMIT through
`api.realtime.WorldBlocks`. Notification consumes `FriendRequestSent`, `FriendRequestAccepted`, `FriendRequestClosed`, `FriendshipEnded`, `MessageSent`, `ConversationRead`,
`MessagesForgotten` and `MessagesRedacted` events BEFORE_COMMIT; its realtime delivery remains after commit.
The existing message event gates, including retained-preview redaction while messages are off, stay unchanged.
`MessageChanges` still pushes through `MessagePusher` after commit. No outbox is added.

Message locking remains per-user advisory locks → conversation → message → participant → notification,
with ADR-0030's ordering and SKIP LOCKED rules. Block and message advisory-lock namespaces and the single-key
social advisory lock are copied unchanged. Invitation delivery still uses one short REQUIRES_NEW transaction
per recipient, and redaction still joins the gathering takedown transaction.

The friend, block and message account-deletion listeners remain three separate listeners under
`social.infrastructure.identity`, each cleaning up after UserDeletedEvent commits with a new transaction.
A failure in one does not skip the others. The message listener retains its three-attempt lock-race retry and
the existing final-failure limitation tracked in TD-045.

### Compatibility and storage

This is a behavior-preserving consolidation. Keep HTTP paths, methods, operationIds, tags, schema names and JSON
shapes; keep protobuf field numbers, payloads and refusal strings. The web requires no change. Friends remain
always available, messages retain `loft.features.messages`, and block endpoints retain their existing
`loft.features.voice` gate. Reports and administrator report review retain that same voice gate. Block target
existence still includes accounts that have not onboarded. Block path IDs still use Uuids.canonical: uppercase
UUIDs are accepted and normalized, and malformed or noncanonical forms still map to COM-400.

Keep error enums by wire-code family: SocialErrorCode (SOC-), MessageErrorCode (MSG-, including both MSG-010
statuses), and BlockErrorCode (MOD-001/002/003). **Social owning MSG- and MOD-001–003 is an explicit exception to
the rule that a prefix identifies its owning BC.** The web branches on literal codes, so their values, HTTP statuses and
messages stay frozen. ModerationErrorCode retains MOD-002 for reports and MOD-004–009; its retired MOD-001/003
numbers are not reused. MOD-002 therefore remains in both relevant enums with the same wire meaning.

Keep `blocks`, `reports`, `conversation`, `conversation_participant`, `message`, `message_setting`,
`social_friend_requests`, `social_friendships` and `social_settings` unchanged. No Flyway migration, table rename,
constraint rename or cross-BC foreign key is introduced. Entity simple names and JPQL entity names are unchanged.
Both the previous image and the consolidated image use the same schema; consolidation itself needs no rollback SQL.
Existing milestone rollback procedures still apply to earlier schema versions.

## Consequences

Relationship and message policy now has one context owner and fewer boundary-only ports, adapters and modules.
The tradeoff is that social contains several independent aggregates and frozen error-code prefixes; naming and
aggregate package rules make those distinctions explicit. Message policy, retention, notification behavior and
accepted operational limitations continue under social. Personal mute remains client-only.

## Supersession

- [ADR-0024](0024-social-bc.md): supersedes moderation's ownership of user blocking, the block-query edge and ports,
  the synchronous block-cleanup listener, and the “Moderation” alternative's separation of these relationships.
  Friend/request policy, limits, presence caching and persistence decisions remain in force.
- [ADR-0030](0030-message-bc.md): supersedes the separate message BC/modules and their dependency/port ownership.
  Its send policy, locking, retention, reporting and notification decisions remain in force under social.
- [ADR-0028](0028-notification-bc.md): message event consumption now uses notification → social; atomic event
  ingestion and after-commit delivery remain unchanged.
- [ADR-0032](0032-studio-gatherings.md): invitation delivery and redaction now use gathering → social; event policy,
  scheduling, locking and moderation behavior remain unchanged.

The older ADR bodies remain historical records, with a partial-supersession note beneath each Status.
