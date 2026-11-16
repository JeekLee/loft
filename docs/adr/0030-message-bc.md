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

**Rate (R9, R28).** 10 sends and 30 recipient lookups per rolling 60 s per user, in memory with the injected `Clock`
(single instance, ADR-0002; a restart forgets). Only a send that passed every other check takes a send permit; lookups
count every attempt (enumeration brake). In front of everything, every `POST /api/me/messages` spends one of **60
requests per rolling minute per user** whatever its outcome (refusals and replays included, ruling R28), so refusal
codes cannot be probed and the per-sender lock cannot be hammered unthrottled; R9's 10 messages per minute is
unchanged. All three answer MSG-008 with `Retry-After`. The skill's `@RateLimited` interceptor is not used: it answers
`COM-429`, while R9 needs MSG-008, and R7 makes the message rate the *last* check (after the policy), which a
pre-handler interceptor cannot express. Recipient lookup is exact-only and never returns a list.

**Storage (R6).** `conversation`, `conversation_participant`, `message`, `message_setting`, no cross-BC foreign keys.
Ids are UUIDv7 strings in the `"C"` collation, generated monotonically in this instance (a 12-bit counter within a
millisecond) with `created_at` = the id's millisecond, so string order, (created_at, id) order and send order agree.
A send is one transaction: per-user advisory locks on **both** people, taken in one order (the canonical id string,
so A→B and B→A never deadlock; quota and clientId checks see committed state), then a re-check that the sender still
exists (else COM-401), the `(sender_id, client_id)` replay check (the same clientId returns the stored message without
checks, event or push — only for the same recipient and the same text after normalisation; anything else is **409
MSG-010**, so a client is never told that a different message was delivered),
the policy, get-or-create the conversation (`insert … on conflict (user_low, user_high) do nothing`, then select: two
first sends between the same pair converge on one row), the message insert, the conversation's last message (never
moved back), the counterpart's `unread_count + 1` and the sender's `has_sent`. The conversation row is read
`for update`: the purge deletes with `for update skip locked`, so it passes a conversation that is being written to; if
the purge deleted it first, the send simply creates a fresh conversation (no foreign-key failure). Sending into a
conversation that had gone quiet past 90 days recounts both unread counts exactly (invisible old messages stop
counting). The `+1` is skipped when the new message sorts at or behind the recipient's read cursor: the two people send
under different locks, so an id minted earlier can commit after the other side already read past a later one. Participant rows
are locked in (conversation, user) order by a `select … for update` of their own before any recount, so the recount
statement starts from a snapshot taken after the locks (a READ COMMITTED update that waited for a row lock would recount
from its pre-wait snapshot). Read-up-to moves the cursor forward only
and recounts unread exactly in a second statement after the row lock, so a concurrent send's increment is neither lost
nor doubled.

**One lock order (deadlock freedom).** Every path that locks message-BC rows takes them in this order, and within a
level in a fixed order:

1. per-user advisory locks — ascending lock key (`hashtext` of the id, computed and sorted by PostgreSQL, each distinct
   key once), so two ids with colliding keys cannot be taken in opposite orders;
2. conversation rows — by id (`for update`);
3. message rows (inserted or deleted);
4. participant rows — by (conversation, user) (`select … for update`).

Send: 1 (both people) → 2 (`getOrCreate`) → 3 (insert) → 4 (append's unread/has_sent, quiet recount). Account deletion
(`forget`): 1 (the user) → 2 (all the user's conversations, ascending) → 3 (delete their messages) → 4 → updates and
deletes of rows it already holds. Read-up-to: 4 only (one row). Message purge: 3 (`for update skip locked`) → 4 (recount).
Conversation purge: 2 (`for update skip locked`) → its cascade into 3 and 4. A transaction only ever waits for a lock
at a level at or after the levels it holds, except where `skip locked` makes it not wait at all (the purges skip what a
send or a deletion holds), so no wait cycle can form. Each level uses its own key space, so the comparators of different
levels (lock key, conversation id, (conversation, user)) never need to agree. One exception to "waits only at later levels": the
conversation purge's `on delete cascade` removes participant rows (4) before message rows (3). That is safe because the
cascade only reaches rows of conversations the purge itself locked through `skip locked` (no send or deletion holds
those), and because the two purges run **sequentially** in one job (messages first, then conversations). They must never
run concurrently — no second instance of the job and no parallel batches — or the cascade's 4→3 and the message purge's
3→4 could form a cycle. Read-only queries take no row locks.
`MessageRaceIT` holds the purge between deleting an old message and locking participants while the deletion cleanup
runs: in the earlier order (participants before messages) PostgreSQL chose the cleanup as deadlock victim and a
message survived; now both commit. As a belt-and-braces measure the `UserDeletedEvent` cleanup retries a lost lock race
(deadlock victim or lock timeout) in a fresh transaction up to 3 times and logs an error on final failure, so R13 never
breaks silently.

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

**Account deletion (R13).** On `UserDeletedEvent` (AFTER_COMMIT, REQUIRES_NEW, like the other cleanups) the cleanup
first takes the deleted user's advisory lock — the same lock every send by or to that user holds until commit — so an
in-flight send commits first and its message is deleted with the rest, and any later send re-checks the accounts under
the lock and is refused (COM-401 for the deleted sender, MSG-002 for the deleted recipient; no orphan participant row).
Then every message
of the deleted user's conversations goes (sent and received; the counterpart keeps no copy), with the user's
participant rows and setting. The counterpart keeps a tombstone conversation (`counterpart_deleted`, no messages,
unread 0, refusal MSG-002) and gets it pushed; the 90-day purge removes it, keyed on `last_message_at`.

**Text safety (R14).** Plain text, stored as typed except that C0 control characters other than `\n` are stripped
(CRLF becomes LF), then 1–500 code points and not blank-only — where blank also means Unicode space separators and the
invisible fillers U+200B–U+200D, U+2060, U+FEFF, U+115F, U+1160 and U+3164 (only the check ignores them; the body is
stored as typed) (the column checks `char_length` too). Nothing interprets
HTML or markdown; previews are one line of at most 80 code points.

## Consequences

Senders get immediate, explicit refusals without learning about blocks. The per-user locks serialize the sends of and
to one person (cheap; sends are small transactions), make the quota exact and close the deletion race. In-memory rate limits reset on restart and would need a
shared store with multiple instances (ADR-0002). `canSend` per summary costs a few indexed queries per listed
conversation (a page is at most 50). Push is best-effort; REST stays the source of truth. Adding a new consumer means a
new BC edge to message, never message calling out.
