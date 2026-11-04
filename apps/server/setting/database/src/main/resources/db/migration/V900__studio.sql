-- studio (M4 S2): floors, studios (allocation aggregate), applications, notices. Runs with search_path = loft.
-- Temporary version V900 while unmerged (ruling R13): renumbered to the next free version just before merge.
-- User ids are identity's UserId values (canonical UUID strings); no foreign key crosses the BC boundary.
-- Text lengths are in characters (PostgreSQL varchar counts code points), matching the domain's limits.

-- Allocation floors (2 and up). Floor 1 is static (main hall + public studios) and has no row. Floors are only
-- added, never deleted. The floor-2 row doubles as the allocation lock: approvals take it FOR UPDATE.
create table studio_floor (
    number     integer     not null,
    created_at timestamptz not null,
    constraint studio_floor_pk primary key (number),
    constraint studio_floor_number_ck check (number >= 2)
);

-- M2's test floor 2 becomes the real floor 2 (ruling R2): it always exists, with 4 empty slots.
insert into studio_floor (number, created_at) values (2, now());

-- Studios: the two public ones on floor 1 and every allocation (one row per allocation; a slot allocated again
-- after a revoke or return is a new row with a new id). Ended rows (REVOKED/RETURNED) stay as history.
create table studio (
    id           varchar(36)  not null,
    kind         varchar(16)  not null,
    floor        integer      not null,
    slot         integer      not null,
    name         varchar(20)  not null,
    intro        varchar(200) not null,
    -- The single source of truth for the owner (null for public studios).
    owner_id     varchar(36),
    -- BCrypt hash of the lock password; null when open. The plain password is never stored.
    lock_hash    varchar(72),
    -- Bumped by every lock, unlock, revoke and return: entry grants from an older lock state are refused.
    lock_version bigint       not null,
    status       varchar(16)  not null,
    allocated_at timestamptz  not null,
    ended_at     timestamptz,
    -- Optimistic lock.
    version      bigint       not null,
    constraint studio_pk primary key (id),
    constraint studio_kind_ck check (kind in ('PUBLIC', 'ALLOCATED')),
    constraint studio_status_ck check (status in ('ALLOCATED', 'REVOKED', 'RETURNED')),
    constraint studio_slot_ck check (slot between 1 and 4),
    constraint studio_kind_floor_owner_ck check (
        (kind = 'PUBLIC' and floor = 1 and owner_id is null and status = 'ALLOCATED')
        or (kind = 'ALLOCATED' and floor >= 2 and owner_id is not null)),
    constraint studio_ended_ck check ((status = 'ALLOCATED') = (ended_at is null)),
    constraint studio_ended_unlocked_ck check (status = 'ALLOCATED' or lock_hash is null)
);

-- One active studio per slot (concurrent approvals are serialized by the floor-2 lock; this is the last defence)
-- and one active studio per user ("1인 1작업실"). StudioRepositoryImpl translates violations by these names.
create unique index studio_location_active_uk on studio (floor, slot) where status = 'ALLOCATED';
create unique index studio_owner_active_uk on studio (owner_id) where status = 'ALLOCATED';

insert into studio (id, kind, floor, slot, name, intro, owner_id, lock_hash, lock_version, status, allocated_at,
                    ended_at, version)
values ('public-1', 'PUBLIC', 1, 1, '공개 작업실 1', '', null, null, 0, 'ALLOCATED', now(), null, 0),
       ('public-2', 'PUBLIC', 1, 2, '공개 작업실 2', '', null, null, 0, 'ALLOCATED', now(), null, 0);

-- Applications: PENDING until an admin approves (studio_id set) or rejects (reject_reason set). No withdraw.
create table studio_application (
    id            varchar(36)  not null,
    applicant_id  varchar(36)  not null,
    name          varchar(20)  not null,
    intro         varchar(200) not null,
    status        varchar(16)  not null,
    submitted_at  timestamptz  not null,
    decided_at    timestamptz,
    decided_by    varchar(36),
    reject_reason varchar(200),
    studio_id     varchar(36),
    version       bigint       not null,
    constraint studio_application_pk primary key (id),
    constraint studio_application_status_ck check (status in ('PENDING', 'APPROVED', 'REJECTED')),
    constraint studio_application_decision_ck check (
        (status = 'PENDING' and decided_at is null and decided_by is null and reject_reason is null
            and studio_id is null)
        or (status = 'APPROVED' and decided_at is not null and decided_by is not null and reject_reason is null
            and studio_id is not null)
        or (status = 'REJECTED' and decided_at is not null and decided_by is not null and reject_reason is not null
            and studio_id is null))
);

-- One pending application per user; StudioApplicationRepositoryImpl translates a violation into STU-008.
create unique index studio_application_pending_uk on studio_application (applicant_id) where status = 'PENDING';
-- The admin's queue: pending, oldest first.
create index studio_application_pending_idx on studio_application (submitted_at) where status = 'PENDING';

-- Results shown to a user until acknowledged (ruling R9).
create table studio_notice (
    id           varchar(36) not null,
    recipient_id varchar(36) not null,
    kind         varchar(16) not null,
    studio_name  varchar(20) not null,
    reason       varchar(200),
    floor        integer,
    slot         integer,
    created_at   timestamptz not null,
    acked_at     timestamptz,
    constraint studio_notice_pk primary key (id),
    constraint studio_notice_kind_ck check (kind in ('APPROVED', 'REJECTED', 'REVOKED')),
    constraint studio_notice_location_ck check ((floor is null) = (slot is null))
);

create index studio_notice_unacked_idx on studio_notice (recipient_id, created_at) where acked_at is null;
