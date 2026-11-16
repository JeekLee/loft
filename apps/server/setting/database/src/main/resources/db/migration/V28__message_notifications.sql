-- M22 message inbox items (ADR-0030 "알림"). Placeholder version: the orchestrator renumbers it before merge.
alter table notification drop constraint notification_kind_check;
alter table notification add constraint notification_kind_check check (kind in (
 'STUDIO_APPROVED','STUDIO_REJECTED','STUDIO_REVOKED','FRIEND_REQUEST_RECEIVED','FRIEND_REQUEST_ACCEPTED',
 'FRIEND_PERFORM_STARTED','MESSAGE_RECEIVED'));

-- At most one unread MESSAGE_RECEIVED item per (recipient, sender): unread messages from one sender collapse into it.
-- The same index finds that item (send collapse, conversation read) and arbitrates two sends committing at once: the
-- second insert waits for the first transaction, inserts nothing (on conflict do nothing) and collapses into the
-- committed row under its row lock. A read item leaves the index, so the next message starts a new row.
create unique index notification_message_unread_uniq on notification(recipient_id, actor_id)
 where kind = 'MESSAGE_RECEIVED' and read_at is null;

-- Account deletion blanks the preview of every message item about the deleted sender (ruling R30), read or not.
create index notification_message_actor_idx on notification(actor_id) where kind = 'MESSAGE_RECEIVED';
