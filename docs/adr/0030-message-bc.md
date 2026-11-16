# ADR-0030: Message bounded context (쪽지)

- Status: Accepted (M22 S1; dark behind `loft.features.messages` until the M22 LAUNCH commit)
- References: ADR-0002, ADR-0003, ADR-0011, ADR-0024 (social), ADR-0028 (notification), M22 rulings R1–R14 (`.superpowers/sdd/2026-11-16-m22-messages/progress.md`)

## Context

M22 lets anyone send a short plain-text message (쪽지) to anyone else, friend or not. That needs conversations, a read
cursor per participant, a "who may message me" setting, send rules that protect people from strangers (blocks,
settings, a daily quota, a rate limit), retention, and cleanup on account deletion. None of this is an inbox item
(notification), a relationship (social) or a safety record (moderation): it has its own identity, lifecycle and
invariants, so it is a new BC rather than an extension of one of those.

## Decision

**A thirteenth BC, `message`**, with the four ADR-0011 modules `message-{domain,app,infra,api}` (package
`com.jeeklee.loft.message`). It owns `Conversation` (one per unordered user pair, created lazily by the first send;
`initiator` records who sent first), `Message`, the participant's read cursor and denormalised unread count,
`ReceiveSetting` (EVERYONE/FRIENDS/NOBODY, no row = EVERYONE) and `MessagePolicy`.

**Ownership boundaries and edges (R2, acyclic).** `message → identity, social, moderation`, each through a port in
message-app implemented in message-infra against the callee's app module: `MessageMembers` (identity: onboarded
accounts, names, tags, exact `이름#1234` lookup through identity's normalisation — the same path social uses for friend
requests), `MessageFriendships` (a new public social-app query `FriendshipQueries.areFriends`; message never reads
social tables), `MessageBlocks` (moderation-app `BlockDao.exists`, one direction, asked both ways). Moderation does not
know message (a message report hands moderation a snapshot, M22 R). Notification consumes message's events
(`notification → message`, M22 N); message never calls notification. CONTEXT_MAP, the ArchUnit allow-list and the
Gradle module boundaries carry the edges.

**Send policy (R7), server-side on every send, first failure wins:** body (MSG-001) → recipient missing or deleted
(MSG-002; Loft has no account ban, so "banned" means deleted) → self (MSG-003) → I blocked them (MSG-006) → they blocked
me **or** they receive from nobody (MSG-004) → friends only and we are not friends (MSG-005) → daily quota (MSG-007) →
rate (MSG-008). "They blocked me" deliberately shares NOBODY's code and copy, so a sender can never learn about a block
(the hidden-block choice); only the blocker's own side sees MSG-006, which reveals nothing new to them. Existing
conversations follow the current setting and blocks; history stays readable. `MessagePolicy` is pure (facts in, code
out); the use case gathers the facts. Every summary carries `canSend`/`refusal` (the same policy for viewer →
counterpart, rate excluded) so the composer can show the refusal before typing.

**Daily quota (R8).** A message counts (`counts_toward_quota`, fixed at send time) iff the recipient is not the
sender's friend and has never sent in that conversation. The quota is the number of distinct conversations holding the
sender's counting messages in the last rolling 24 h; the send that would make it 21 is refused. Several messages to one
unanswered person count once; once they answer, nothing later in that conversation counts. A partial index
`(sender_id, created_at) where counts_toward_quota` answers it.

**Rate (R9).** 10 sends and 30 recipient lookups per rolling 60 s per user, in memory with the injected `Clock`
(single instance, ADR-0002; a restart forgets). Only a send that passed every other check takes a permit; lookups count
every attempt (enumeration brake). MSG-008 carries `Retry-After`. Recipient lookup is exact-only and never returns a
list.

**Storage (R6).** `conversation`, `conversation_participant`, `message`, `message_setting`, no cross-BC foreign keys.
Ids are UUIDv7 strings in the `"C"` collation, generated monotonically in this instance (a 12-bit counter within a
millisecond) with `created_at` = the id's millisecond, so string order, (created_at, id) order and send order agree.
A send is one transaction: a per-sender advisory lock (quota and clientId checks see committed state), the
`(sender_id, client_id)` replay check (the same clientId returns the stored message without checks, event or push),
the policy, get-or-create the conversation (`insert … on conflict (user_low, user_high) do nothing`, then select: two
first sends between the same pair converge on one row), the message insert, the conversation's last message (never
moved back), the counterpart's `unread_count + 1` and the sender's `has_sent`. Read-up-to moves the cursor forward only
and recounts unread exactly in a second statement after the row lock, so a concurrent send's increment is neither lost
nor doubled.

**Transport (ADR-0003, ADR-0028).** message-app publishes `MessageSent` inside the send transaction and
`ConversationRead` inside the read transaction (consumers that write join with BEFORE_COMMIT). `MessageChanges`
registers one synchronization per transaction and, only after commit, opens a fresh read transaction and pushes
`MessagesChanged` (ServerMessage 230, direct, seq 0) to every connection of both participants — each with their own
summary, the counterpart's read cursor and their own unread-conversation count — through `api.realtime.WorldMessagePusher`
(`WorldOutbound.toUser`, unjoined tabs included). Rollback pushes nothing. No outbox: clients refetch the first REST
page on (re)connect. The flag `loft.features.messages` (default false) removes the controllers (404) and makes the
pusher drop everything; storage, purge and deletion cleanup run either way.

**Retention (R12).** Reads hide anything older than 90 days. A daily job (04:30 Asia/Seoul) deletes old messages, then
conversations whose last message is older than 90 days (tombstones included), in batches of 500 per short
REQUIRES_NEW transaction, at most 200 batches per run, with SKIP LOCKED; unread counts are recounted where messages
were removed.

**Account deletion (R13).** On `UserDeletedEvent` (AFTER_COMMIT, REQUIRES_NEW, like the other cleanups) every message
of the deleted user's conversations goes (sent and received; the counterpart keeps no copy), with the user's
participant rows and setting. The counterpart keeps a tombstone conversation (`counterpart_deleted`, no messages,
unread 0, refusal MSG-002) and gets it pushed; the 90-day purge removes it, keyed on `last_message_at`.

**Text safety (R14).** Plain text, stored as typed except that C0 control characters other than `\n` are stripped
(CRLF becomes LF), then 1–500 code points and not blank-only (the column checks `char_length` too). Nothing interprets
HTML or markdown; previews are one line of at most 80 code points.

## Consequences

Senders get immediate, explicit refusals without learning about blocks. The per-sender lock serializes one person's
sends (cheap; sends are small) and makes the quota exact. In-memory rate limits reset on restart and would need a
shared store with multiple instances (ADR-0002). `canSend` per summary costs a few indexed queries per listed
conversation (a page is at most 50). Push is best-effort; REST stays the source of truth. Adding a new consumer means a
new BC edge to message, never message calling out.
