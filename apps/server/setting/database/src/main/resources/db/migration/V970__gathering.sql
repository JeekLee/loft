create extension if not exists btree_gist;
create table gathering (
 id varchar(36) primary key,
 venue_kind varchar(8) not null check (venue_kind in ('STUDIO','HALL')),
 venue_key varchar(64) not null,
 studio_id varchar(36),
 owner_id uuid,
 created_by uuid not null,
 kind varchar(16) not null check (kind in ('PERFORMANCE','LISTENING','JAM','MEETUP')),
 title varchar(160) not null check (char_length(title) between 1 and 40),
 description varchar(1200) not null check (char_length(description) between 0 and 300),
 starts_at timestamptz not null,
 ends_at timestamptz not null,
 ended_early_at timestamptz,
 effective_ends_at timestamptz generated always as (coalesce(ended_early_at,ends_at)) stored,
 cancelled_at timestamptz,
 cancel_reason varchar(16) check (cancel_reason in ('OWNER','ADMIN','TAKEDOWN','STUDIO_CLOSED','OWNER_DELETED')),
 notify_friends boolean not null default false,
 invited_count int not null default 0,
 client_id uuid,
 version int not null,
 created_at timestamptz not null,
 updated_at timestamptz not null,
 check (ends_at > starts_at),
 check ((cancel_reason is null) = (cancelled_at is null)),
 check ((venue_kind = 'HALL') = (venue_key = 'hall')),
 check ((venue_kind = 'STUDIO' and studio_id is not null and studio_id = venue_key) or (venue_kind = 'HALL' and studio_id is null)),
 check (ended_early_at is null or ended_early_at between starts_at and ends_at),
 constraint gathering_no_overlap exclude using gist
 (venue_key with =, tstzrange(starts_at,effective_ends_at,'[)') with &&) where (cancelled_at is null)
);
create index gathering_venue_starts_idx on gathering (venue_key,starts_at) where cancelled_at is null;
create index gathering_visible_end_idx on gathering (effective_ends_at) where cancelled_at is null;
create index gathering_past_idx on gathering (venue_key,(coalesce(cancelled_at,effective_ends_at)) desc);
create index gathering_purge_idx on gathering ((coalesce(cancelled_at,effective_ends_at)));
create unique index gathering_client_uniq on gathering (created_by,client_id) where client_id is not null;
