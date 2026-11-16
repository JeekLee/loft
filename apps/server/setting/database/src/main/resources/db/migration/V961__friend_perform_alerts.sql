-- M22 friend studio perform alerts (ADR-0031). Placeholder version: the orchestrator renumbers it before merge.
alter table notification drop constraint notification_kind_check;
alter table notification add constraint notification_kind_check check (kind in (
 'STUDIO_APPROVED','STUDIO_REJECTED','STUDIO_REVOKED','FRIEND_REQUEST_RECEIVED','FRIEND_REQUEST_ACCEPTED',
 'FRIEND_PERFORM_STARTED'));

-- The 30-minute throttle: the newest alert of one recipient about one friend.
create index notification_perform_pair_idx on notification(recipient_id, actor_id, created_at desc, id desc)
 where kind = 'FRIEND_PERFORM_STARTED';

-- Ending by queue item, the boot sweep and an ended friendship only ever touch live perform items. The item id lives
-- in the jsonb payload (a re-point replaces the whole payload), so a partial expression index over the live rows
-- keeps it small (only performs going on right now) without a second, duplicated typed column.
create index notification_perform_live_item_idx on notification((payload->>'itemId'))
 where kind = 'FRIEND_PERFORM_STARTED' and payload->>'live' = 'true';

-- Absent row = defaults (friend perform alerts on). No cross-BC foreign key.
create table notification_preference (
 user_id uuid primary key,
 friend_perform boolean not null default true,
 updated_at timestamptz not null
);
