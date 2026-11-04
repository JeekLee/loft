-- moderation (M3 V3, rulings R6, R8, R12): blocks and reports. Runs with search_path = loft (Flyway default-schema).
-- Temporary version V900 (ruling R15): renumbered to the next free version when merged.
-- Users are referenced by id only (identity's users.id value; no foreign key across BCs).

-- blocker blocked blocked. A block works both ways in the world; one row per direction someone chose.
create table blocks (
    blocker_id uuid        not null,
    blocked_id uuid        not null,
    created_at timestamptz not null,
    constraint blocks_pk primary key (blocker_id, blocked_id),
    constraint blocks_not_self_ck check (blocker_id <> blocked_id)
);
-- "Blocks involving X" (world join, account deletion) also looks up the blocked side.
create index blocks_blocked_idx on blocks (blocked_id);

-- Reports survive the deletion of either account (no cascade); names are resolved when read.
create table reports (
    id          uuid         not null,
    reporter_id uuid         not null,
    target_id   uuid         not null,
    reason      varchar(16)  not null,
    -- Up to 500 characters (code points); required when the reason is OTHER.
    detail      varchar(500),
    -- Server-side context (ReportContext): target nickname snapshot, time, and the world location when known.
    context     jsonb        not null,
    created_at  timestamptz  not null,
    constraint reports_pk primary key (id),
    constraint reports_reason_ck check (reason in ('HARASSMENT', 'SEXUAL', 'SPAM', 'OTHER')),
    constraint reports_not_self_ck check (reporter_id <> target_id),
    constraint reports_other_has_detail_ck check (reason <> 'OTHER' or detail is not null)
);
-- The admin list: newest first, keyset (created_at, id).
create index reports_newest_idx on reports (created_at desc, id desc);
