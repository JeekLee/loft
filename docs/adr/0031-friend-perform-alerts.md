# ADR-0031: Friend studio perform alerts

- Status: Accepted (M22, 2026-11-16)
- References: ADR-0003, ADR-0011, ADR-0015, ADR-0017, ADR-0028; M22 rulings R16–R20c, R24

## Context

M22 adds the first new inbox kind on top of the notification BC (ADR-0028): when a **friend** starts a perform in **their own allocated studio**, every eligible friend gets a toast and an inbox item with "작업실로 가기". Perform state is in memory and changes under playback's channel lock, so the alert must never block playback, never offer a stale action (an ended perform, an ended friendship, a restarted server) and never spam.

## Decision

**Event source (verified in playback).** Perform start/stop is owned by playback: `PlaybackEngine` calls `PerformStages.begin/end` under its channel lock (ADR-0015, ADR-0017) and `WorldPerformStages` (playback-infra) forwards to world. The same hook hands playback-app events `PerformStarted(studioId, itemId, performerId, at)` / `PerformEnded(studioId, itemId, at)` to `PerformEventPublisher`, which only reads the clock and enqueues. One dedicated daemon platform thread (`playback-perform-events`) publishes them in call order, so a start always precedes the end of the same item. Listeners run on that thread: a slow listener delays later alerts, never playback; a listener exception is logged and dropped. At shutdown the publisher is a `SmartLifecycle` stopped in phase `DEFAULT_PHASE - 3000` (after the web server, before the world feed/runtime and before any bean is destroyed): it publishes what is already queued for at most 5 s and drops later calls; the boot sweep ends anything lost. Events fire only while perform stages are enabled (`loft.features.perform`): **that capability is the kill switch; the alert has no flag of its own.** Hall channels never fire.

**Consumer checks (notification-infra `PerformNotificationSource` → `FriendPerformAlerts`).** Each event runs in its own transaction on the event thread:
1. Studio: the studio must be the performer's active **allocated** studio (`PerformStudios` → studio's `StudioQueries.ownedActive`); else nothing. Public studios and somebody else's studio never alert.
2. Friends: social's public query `FriendQueries.friendsOf` (ids only), never social tables.
3. Per friend: preference on (`notification_preference.friend_perform`, absent = on), no block in either direction (`FriendQueries.blockedEitherWay`), not already inside that studio (`StudioOccupancy`, implemented in `api.realtime` from the world actor's published room-membership copy: a non-blocking read, never a world command), then the throttle.
4. Insert `FRIEND_PERFORM_STARTED` (actor = performer, payload `{studioId, floor, slot, itemId, live:true}`, dedupe `perform:<itemId>:<recipient>`) and push after commit through `NotificationChanges` (`NotificationsChanged` 220, direct seq 0).

**Throttle and re-point (R18).** At most one alert per (recipient, friend) per 30 minutes, measured from the existing item's `created_at` (index `notification_perform_pair_idx (recipient_id, actor_id, created_at desc, id desc) where kind='FRIEND_PERFORM_STARTED'`). Inside the window a new perform **re-points** the existing item: its payload becomes the new perform (`itemId`, studio, `live:true`); `created_at` and read state stay; an upsert push follows. The web toasts only for a newly seen id with `live=true`, so a re-point never toasts, and the item never says "끝났어요" while the friend is live again.

**Stale-action rules (R19).** `PerformEnded(itemId)` sets `live=false` on every live item following that queue item and pushes each recipient ("· 끝났어요", no button). Social publishes `FriendshipEnded(a, b)` inside the unfriend transaction and inside the synchronous block cleanup when a friendship existed; notification consumes it BEFORE_COMMIT and ends live perform items between the two in both directions (a rolled-back block leaves them live). "작업실로 가기" reuses the friend visit path (`VisitFriendStudio`), whose own checks still refuse a visit that became invalid.

**Boot sweep.** Stages live in memory, so at boot every live perform item is set ended (`PerformAlertBootSweep`, a `SmartLifecycle` in phase 0: before the web server opens, so no new perform can start and be swept). Ending queries share one predicate (`kind='FRIEND_PERFORM_STARTED' and payload->>'live'='true'`) served by the partial expression index `notification_perform_live_item_idx ((payload->>'itemId'))`. The item id stays in the jsonb payload (a re-point replaces the payload as one value) rather than a duplicated typed column; the partial index only holds performs that are live right now.

**Friends list.** `FriendPresence.Presence.performing {floor, slot}` comes from the same world `Locate` read as presence: the friend holds the live stage of the room they are in and that room is an allocated studio (public studios have no floor/slot to show). Perform upserts on the web invalidate the friends query like friend kinds.

**Preferences.** Notification-owned `notification_preference(user_id pk, friend_perform, updated_at)`; `GET|PUT /api/me/notification-preferences {friendPerform}` (missing/null value → `NTF-003`; malformed JSON stays the global `COM-400`). Account deletion removes the row with the inbox.

## Consequences

- New edge `notification → playback` (event consumption only; CONTEXT_MAP, ArchUnit, Gradle). No other BC calls notification.
- A failed `PerformEnded` handling (e.g. a transient DB error) is retried once, at once, on the perform-event thread (its own transaction; never on the playback path). If both attempts fail, the items stay `live:true` with "작업실로 가기" until the next re-point by that friend or the next boot sweep — on a single long-running instance that window can be long; the visit itself is still re-checked by the server. `FriendshipEnded` needs no retry: it is consumed BEFORE_COMMIT in the social transaction, so a failure rolls back the unfriend/block itself.
- Cost: `started` reads preference, block state and the latest pair item per friend (three small indexed queries each) in one transaction on the event thread. Fine at the 200-friend cap; batch the preference and block lookups if the cap grows.
- Race: a block committing between `friendsOf` and the insert/re-point can leave one live item between the two until that perform ends; accepted because `VisitFriendStudio` refuses the visit server-side.
- Alerts are best effort after the perform began: a crash between the stage and the consumer loses that alert (no outbox, ADR-0003); the boot sweep guarantees nothing stale remains.
- The world's room copy may lag a just-entered friend by one command (one extra alert at most).
- Disabling `loft.features.perform` stops new alerts; existing items end at the next boot.
