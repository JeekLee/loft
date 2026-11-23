# ADR-0030: Message bounded context (쪽지)

- Status: Accepted (M22 S1; dark behind `loft.features.messages` until the M22 LAUNCH commit, on in production since LAUNCH 2026-11-17)
- Partly superseded by [ADR-0033](0033-social-absorbs-message-and-blocks.md) (social ownership and dependency edges; earlier policy decisions remain in force).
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
5. notification rows (the notification BC's inbox items, written BEFORE_COMMIT by a send, a read-to-latest or the
   account-deletion forget; see "알림" below).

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

**Text safety (R14).** Plain text, stored as typed except that C0 control characters other than `\n` and the bidi
embedding/override/isolate controls U+202A–U+202E and U+2066–U+2069 are stripped (CRLF becomes LF; the bidi controls
could visually reorder a preview or the admin evidence line, final review serverA m5), then 1–500 code points and not blank-only — where blank also means Unicode space separators and the
invisible fillers U+200B–U+200D, U+2060, U+FEFF, U+115F, U+1160 and U+3164 (only the check ignores them; the body is
stored as typed) (the column checks `char_length` too). Nothing interprets
HTML or markdown; previews are one line of at most 80 code points.

## 알림 (M22 N, rulings R15, R29, R30)

**Event → item.** message-app publishes `MessageSent` and `ConversationRead` inside the send/read transaction;
notification-infra `MessageNotificationSource` consumes them `BEFORE_COMMIT` (edge `notification → message`; message
never calls notification). Storing joins the message transaction, so a rolled-back send leaves no item, and
`NotificationChanges` pushes once per committed transaction. The consumer bean exists only while
`loft.features.messages` is on (R4: no item can be created while off, not even by an in-process send).

**Collapse rule.** Unread messages from one sender are one `MESSAGE_RECEIVED` item (kind 7) per (recipient, sender),
payload `{conversationId, count, preview, lastMessageId}`, actor = sender, dedupe `message:<first messageId>`. A new
message adds 1 to `count`; when it is newer than `lastMessageId` (UUIDv7 order) it also takes over `preview`,
`lastMessageId`, `conversationId` and moves `created_at` to its send time, so the item sorts to the top and "3분 전" is
the latest message's age (`Notification.addMessage`). The id stays, so the web updates the row in place. An unread
item older than the 30-day inbox (not yet purged) is retired (marked read) instead of swallowing the new message.
REST `message: {conversationId, count, preview} | null`; proto `NotificationMessage message = 9`.

**Read sync, and why the two reads differ.** Opening the inbox marks the visible rows read (M20 R14): it means "I have
seen that X wrote", not "I read the messages", so the conversation's unread count does not change, and the next
message starts a new row. Reading the conversation up to the latest message (`ConversationRead.readToLatest`) marks that
sender's unread item read and pushes it; a partial read (something from the sender still unread) keeps it. The
conversation read is the stronger signal and covers the inbox; the inbox read never moves the message read cursor, so
"읽음" receipts only ever mean the thread was shown.

**Race safety.** A partial unique index `notification_message_unread_uniq (recipient_id, actor_id) where kind =
'MESSAGE_RECEIVED' and read_at is null` holds at most one unread item per pair. The writer locks that row
(`select … for update`) and collapses into it; with no row it inserts with `on conflict (…) where … do nothing`. A
concurrent insert of the same pair makes the second insert wait for the first transaction; if that commits, the second
inserts nothing, loops, locks the committed row and collapses (bounded to 3 rounds). Chosen over a plain row lock
because nothing exists to lock before the first insert, and over one `insert … on conflict do update` statement because
the collapse rule then stays in the domain (unit-tested) instead of in SQL. The message BC already serialises one
pair's sends (its per-user advisory locks), but the inbox does not rely on another BC's lock. Mark-read and collapse
meet on the same row lock: a read that wins makes the row leave the index, and the waiting send inserts a new item.
`MessageNotificationIT` races two transactions directly (the second is seen blocked on the first's index entry);
without the unique index that test fails.

**Deleted sender (R30, R32).** Items whose actor is deleted stay in the recipient's inbox and render neutral (no name,
no button, as in M20). Because the counterpart keeps no copy of a deleted user's messages (R13), their previews are
blanked; rows, counts and read state stay, and the changed items are pushed. W2 shows no preview line when it is empty.
The blanking happens in the message BC's account-deletion transaction: `MessageAccountDeletion` publishes
`MessagesForgotten(userId)` after deleting the messages, still holding the deleted user's message locks, and
`MessageNotificationSource` blanks BEFORE_COMMIT (index `notification_message_actor_idx`). A send by that user which
was in flight has committed its item before forget got the lock, and every later send is refused, so no preview
survives (R32; `MessageNotificationIT` holds such a send open and asserts the blank). The same handler also deletes the
deleted user's own inbox (M20 R10): a send *to* them that was in flight commits its item before forget gets the lock,
and the identity-event inbox delete may already have run (`MessageNotificationIT` holds that send open too). The earlier
`UserDeletedEvent` pass in `NotificationAccountDeletion` stays as an idempotent fallback (messages flag off, so no
consumer bean; or a message cleanup that gave up after its retries).

**Lock order of the blanking.** Forget takes the message locks (ADR-0030's one global order) and then the notification
rows; a send also holds its message locks when its BEFORE_COMMIT write takes the notification row, and a conversation
read holds the counterpart's participant row (which forget also updates, under its locks) before its notification row.
Every path is message locks / participant row → notification row, never the reverse, so no new cycle. The fallback
takes only notification rows and waits for nothing else; it runs on the same thread as forget (both are AFTER_COMMIT
listeners of one `UserDeletedEvent`), never concurrently with it. Within the notification rows alone, two account deletions at the same moment can still
deadlock (one forget blanks rows `actor = L` while the other deletes the inbox `recipient = L2`, reaching shared rows
through different indexes); PostgreSQL then aborts one, and the message cleanup retries a lost lock race (×3).

**Failure is atomic with the send.** The inbox write joins the send transaction (BEFORE_COMMIT, M20 R3), so an inbox
failure (lock wait, the bounded insert loop giving up, a vanished locked row) rolls back the user's message with a 500.
Atomicity was chosen deliberately: never a message without its item, never an item without its message. M20 R3's cost
applies (the write must stay small and indexed). The failure modes are practically unreachable because the message BC
already serialises one pair's sends.

**Web before W2 (R29).** The regenerated web API types carry the new kind and field. Until W2 (#526) renders message
rows, the inbox list neither shows MESSAGE_RECEIVED rows nor marks them read on open, and pushes keep dropping kind 7.
The unread badge already counts them in dev/e2e (the flag is off in production).

**Kill switch (final review web m4).** While `loft.features.messages` is off, the notification DAO leaves
`MESSAGE_RECEIVED` out of the inbox page, the pushed items and the unread count (REST and push alike), so items left
from a time the flag was on never show a bell count a client without 쪽지 cannot clear. The rows stay and reappear
when the flag is on again; the 30-day retention removes them as usual.

**출시 (M22 LAUNCH, 2026-11-17, #529).** 쪽지는 운영에서 켜진다. 플래그는 두 곳에 있고 함께 바뀐다: 웹은
`apps/web/Dockerfile` 빌드 단계의 `ARG VITE_FEATURE_MESSAGES=true`/`ENV`(빌드 시점에 번들에 들어간다,
`check-production-bundle.mjs` 가 확인), 서버는 `infra/compose.prod.yml` 의 `LOFT_FEATURES_MESSAGES:
${LOFT_FEATURES_MESSAGES:-true}`. `application.yml` 기본은 `false` 로 남는다(맨 jar 는 어둡다, voice·perform 과 같다).
`deploy.sh` 는 `.env.prod` 의 `false`·잘못된 값을 배포 전에 거절하고, 배포 뒤 서버 컨테이너에서 꺼져 있으면 실패하고,
`smoke.sh` 는 공개 번들의 `VITE_FEATURE_MESSAGES:"true"` 를 확인한다(롤백은 그 항목이 아예 없는 pre-M22 대상만 넘어간다,
`infra/scripts/test/messages-rollback.test.sh`). `--status` 는 서버의 `LOFT_FEATURES_*` 를 보여 준다. 다시 끄는 것은
Dockerfile·compose 를 함께 바꾸는 코드 변경이다. 끄면 위 kill switch 대로 서버가 kind 7(`MESSAGE_RECEIVED`) 항목을
목록·push·안 읽은 수에서 숨기고 쪽지 API 는 404 다. 한쪽만 바뀌면(웹 켬·서버 끔이면 ✉ 가 "쪽지를 불러오지 못했어요",
서버 켬·웹 끔이면 지울 수 없는 종 배지) 안 되므로 배포 가드가 둘을 짝으로 검사한다(final review web m4, serverB m4).

## 신고 (M22 R, rulings R2, R26, R36)

**Who.** `POST /api/me/messages/{id}/report {reason, detail?}` (flag-gated like every message route). Only the
participant who did not send the message may report it. The sender, an outsider, an unknown id
and a message older than 90 days all get the same `404 MSG-011`, so nothing about other people's messages leaks
(a non-UUID id or unknown reason is `400 MSG-010`, as elsewhere in this API).

**Snapshot, not a reference.** message-app (`MessageReportService`) reads the message and hands moderation a snapshot
through its port `MessageReports` (message-infra `ModerationMessageReports` → moderation-app
`ReportService.fileMessage`): message id, conversation id, sender (= the report's target), body exactly as sent and
sent time. Moderation stores it in `reports` (`subject_kind = 'MESSAGE'` + four snapshot columns) and never reads
message tables, so the dependency stays `message → moderation` (R2). The snapshot outlives the 90-day purge and the
sender's account deletion (R13: moderation keeps reports; the admin sees "탈퇴한 사용자" with the text intact). This is
the only copy of a message that survives deletion, and only an admin sees it.

**Locks.** Reporting only reads message rows in one transaction (no row or advisory lock), so the lock order above is
not involved. A deletion racing a report either commits first (`MSG-011`, or `MOD-002` when only the account row is
gone) or the report keeps its snapshot.

**Duplicates and limits (R36).** The same rules as every report subject: no dedupe per (reporter, message); the route
shares the existing `report` budget with `POST /api/reports` (5 calls of any outcome per 10 minutes per user,
`429 COM-429`). Reporting does not block, delete or mark anything read; 차단 is its own button.

**Web.** The existing report dialog has a message mode: the sender's name in the title, the reported text quoted as
plain text (2 lines, R36), reasons and detail unchanged, success toast "신고했어요. 운영자가 확인할게요". It opens from the
non-friend bar's 신고 (the newest received message among the loaded ones; disabled when there is none) and from the ⋯
"쪽지 메뉴" of each received bubble (hover/focus on desktop, always shown and 44 px on the phone). The admin reports
tab shows "쪽지 신고" with the text (pre-wrap), "보낸 사람 name#tag · time" (or 탈퇴한 사용자) and the conversation id.

## Consequences

Senders get immediate, explicit refusals without learning about blocks. The per-user locks serialize the sends of and
to one person (cheap; sends are small transactions), make the quota exact and close the deletion race. In-memory rate limits reset on restart and would need a
shared store with multiple instances (ADR-0002). `canSend` per summary costs a few indexed queries per listed
conversation (a page is at most 50). Push is best-effort; REST stays the source of truth. Adding a new consumer means a
new BC edge to message, never message calling out.

**Rollback to pre-M22 code (final review serverB I1).** V27–V29 only add tables, columns, indexes and widened
CHECKs, which a pre-M22 image ignores (`ddl-auto: validate` does not look at extra tables or columns; Flyway ignores
applied future versions by default). Rows are the hazard: a pre-M22 image cannot read `notification.kind =
'MESSAGE_RECEIVED'` (ADR-0031 has the perform kind) or `reports.subject_kind = 'MESSAGE'` and answers 500 for the
inbox and the admin reports list. Rolling the code back is therefore: stop the server, run the cleanup SQL (delete the
kind 6/7 notification rows, move the MESSAGE reports to `loft.m22_rollback_message_reports`), then `deploy.sh
--rollback <sha>`. The pre-deploy backup (ADR-0029) is restored only when the database itself is damaged, because it
drops everything written since the deploy. Procedure and SQL: `docs/runbooks/db-backup-restore.md` "M22 코드 롤백".

## M23 초대 쪽지

`MessageKind`는 TEXT와 GATHERING_INVITE다. TEXT에는 gatheringId가 없고 초대에는 반드시 있다(DB iff CHECK). 초대 본문은 보낼 때 제목 1–40자이며 TAKEDOWN 때만 빈 문자열로 지운다. `Message.preview()`가 "이벤트 초대: 제목"을 만들고 지운 초대는 "이벤트 초대"로 만든다. REST MessageItem은 kind/gatheringId, lastMessage는 kind를 추가하며 proto는 MessageItem 6/7, ConversationLastMessage.kind 5를 추가한다. 기존 클라이언트는 본문을 평문으로 읽을 수 있다.

`GatheringInvitations.send`는 수신자마다 REQUIRES_NEW의 짧은 트랜잭션을 쓴다. 여러 쌍의 사용자 잠금을 한 트랜잭션에 모으면 전역 순서가 깨질 수 있으므로 배치를 쓰지 않는다. M22 `lockUsers`가 PostgreSQL에서 정렬한 distinct hashtext 키 순서로 두 사람의 advisory 잠금을 잡는다. 이후 대화 행 → 쪽지 → 참가자 순서와 append, MessageSent(BEFORE_COMMIT inbox collapse), MessageChanges(after commit push)를 그대로 쓴다. 삭제/차단 양방향/NOBODY/FRIENDS 정책을 재사용하고 친구 여부를 social 포트로 다시 읽는다. 초대는 비친구 할당량과 R9/R28 예산을 소비하지 않는다.

마지막 rolling 24시간에 같은 소유자→수신자 초대가 있으면 조용히 건너뛴다. (sender_id,conversation_id,created_at) 부분 색인이 이를 조회하며 (gathering_id,conversation_id) 부분 unique가 영구 중복 방어다. 취소/수정은 보내거나 지우지 않는다. 탈퇴는 기존 M22 R13처럼 대화의 모든 쪽지를 지우고 상대에게 tombstone을 남긴다. TAKEDOWN의 redact는 대화 id 순으로 행을 잠근 뒤 쪽지 본문만 지우고 요약 갱신을 커밋 뒤 보낸다.

message BC에는 gathering id만 저장한다. 일정·현재 상태·장소는 gathering REST에서 웹이 읽으므로 message → gathering 의존이 없고 BC 그래프가 순환하지 않는다. 알림 BC의 기존 MessageSent collapse는 kind를 알 필요 없이 message-domain이 만든 preview를 그대로 저장한다.

M23 R28: TAKEDOWN도 inbox에 제목을 남기지 않는다. message-app은 같은 redact 트랜잭션에서 `MessagesRedacted(messageIds, recipientIds, preview)`를 발행하며 notification-infra의 기존 message 이벤트 어댑터가 BEFORE_COMMIT에 받는다. MESSAGE_RECEIVED의 현재 lastMessageId가 그 id 중 하나인 행만 "이벤트 초대"로 바꾸고 AFTER_COMMIT에 upsert한다. 읽은 행도 지우며 count/read state는 유지한다. 더 새 쪽지로 collapse된 preview는 건드리지 않는다. 새 알림 종류·스키마·BC 간선은 없다. 잠금은 대화 → 쪽지 → 알림 순서다.
R28의 지우기 전용 리스너는 messages 플래그와 독립적이다. 플래그가 꺼져 있는 동안 내린 초대도, 나중에 플래그를 다시 켰을 때 옛 제목을 노출하지 않는다. 새 쪽지 알림 생성은 기존처럼 messages 플래그에 묶여 있다.

**M23 INV fix 1 — 열린 대화 지우기.** `MessagesChanged.redacted`(새 tag 5)는 `MessageRedaction { message=1, preview=2 }` 목록이다. 내린 초대의 현재 MessageItem(빈 body, 기존 kind/gatheringId)과 중립 미리보기를 커밋 후 두 참가자에게 전달한다. 최신 TEXT 뒤에 있는 초대도 지워지며 새 쪽지나 읽음으로 세지 않는다. 클라이언트는 QueryClient별로 지워진 id와 중립 메타데이터만 보관한다. TAKEDOWN은 되돌릴 수 없으므로 같은 id의 지워진 본문이 언제나 이긴다. 늦은 push·send/read 응답과 REST 페이지 성공에도 이 규칙을 적용해 옛 본문/미리보기가 복원되지 않게 한다. 새 대화 버전이나 HTTP 스키마 변경은 필요하지 않고 R28 inbox 처리도 그대로다.
