-- M22 message BC (ADR-0030, ruling R6). No cross-BC foreign keys. Ids are canonical UUIDv7 strings in the "C"
-- collation, so string order (comparisons, ORDER BY, the indexes) is time order whatever the database default is.
create table conversation (
 id varchar(36) collate "C" primary key,
 user_low uuid not null,
 user_high uuid not null,
 initiator_id uuid not null,
 created_at timestamptz not null,
 last_message_at timestamptz not null,
 last_message_id varchar(36) collate "C",
 constraint conversation_pair_uq unique (user_low, user_high),
 constraint conversation_pair_order_ck check (user_low < user_high)
);
create index conversation_last_message_idx on conversation(last_message_at desc, id desc);

create table conversation_participant (
 conversation_id varchar(36) collate "C" not null references conversation(id) on delete cascade,
 user_id uuid not null,
 last_read_message_id varchar(36) collate "C",
 unread_count int not null default 0,
 has_sent boolean not null default false,
 counterpart_deleted boolean not null default false,
 primary key (conversation_id, user_id)
);
create index conversation_participant_user_idx on conversation_participant(user_id);
-- The envelope badge: unread conversations per user.
create index conversation_participant_unread_idx on conversation_participant(user_id) where unread_count > 0;

create table message (
 id varchar(36) collate "C" primary key,
 conversation_id varchar(36) collate "C" not null references conversation(id) on delete cascade,
 sender_id uuid not null,
 body varchar(2000) not null check (char_length(body) between 1 and 500),
 client_id uuid,
 counts_toward_quota boolean not null default false,
 created_at timestamptz not null
);
create index message_thread_idx on message(conversation_id, created_at desc, id desc);
create index message_created_idx on message(created_at);
create unique index message_client_uq on message(sender_id, client_id) where client_id is not null;
-- Daily non-friend quota (ruling R8): the sender's counting messages of the last 24 h.
create index message_quota_idx on message(sender_id, created_at) where counts_toward_quota;

create table message_setting (
 user_id uuid primary key,
 receive varchar(16) not null check (receive in ('EVERYONE','FRIENDS','NOBODY')),
 updated_at timestamptz not null
);
