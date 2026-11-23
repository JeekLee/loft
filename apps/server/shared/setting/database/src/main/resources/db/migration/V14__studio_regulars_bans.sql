-- Allocation-scoped aggregates; member ids intentionally have no cross-BC foreign key.
create table studio_regular (
 studio_id varchar(36) not null,
 member_id uuid not null,
 added_at timestamptz not null,
 primary key(studio_id, member_id)
);
create index studio_regular_member_idx on studio_regular(member_id);
create table studio_ban (
 studio_id varchar(36) not null,
 member_id uuid not null,
 until timestamptz not null,
 primary key(studio_id, member_id)
);
create index studio_ban_member_idx on studio_ban(member_id);
