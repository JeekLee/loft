-- Additive inbox migration: retain studio_notice for the flag-off path and code rollback.
create table notification (
 id varchar(36) primary key,
 recipient_id uuid not null,
 kind varchar(32) not null check (kind in ('STUDIO_APPROVED','STUDIO_REJECTED','STUDIO_REVOKED','FRIEND_REQUEST_RECEIVED','FRIEND_REQUEST_ACCEPTED')),
 actor_id uuid,
 payload jsonb not null,
 dedupe_key varchar(255) not null unique,
 created_at timestamptz not null,
 read_at timestamptz
);
create index notification_recipient_page_idx on notification(recipient_id,created_at desc,id desc);
create index notification_unread_idx on notification(recipient_id) where read_at is null;
create index notification_created_idx on notification(created_at);

insert into notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at,read_at)
select id,recipient_id::uuid,'STUDIO_'||kind,null,
 jsonb_build_object('studioName',studio_name,'floor',floor,'slot',slot,'reason',reason),
 'studio-notice:'||id,created_at,null
from studio_notice where acked_at is null and created_at > now()-interval '30 days'
on conflict (dedupe_key) do nothing;
