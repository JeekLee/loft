-- playback (M5 P4, rulings R2, R6, R14): channels (a studio's queue, the hall's playlist) and their items.
-- Runs with search_path = loft (Flyway default-schema). TEMPORARY VERSION: renumbered to the next free version at
-- rebase, just before merge (parallel rule 2).
-- The timeline (what plays now, since when) is memory only (ruling R2); this is what survives a restart.
-- Users and uploads are referenced by id only (no foreign key across BCs).

-- One row per channel that was ever changed: 'hall' or 'studio:<studioId>' (studio ids are at most 36 characters).
create table playback_channel (
    channel_id        varchar(48) not null,
    -- The audience delay D for the next item: 400-1500 ms in steps of 50 (PLY-009), default 500.
    listener_delay_ms integer     not null default 500,
    constraint playback_channel_pk primary key (channel_id),
    constraint playback_channel_id_ck check (channel_id = 'hall' or channel_id ~ '^studio:[A-Za-z0-9-]{1,36}$'),
    constraint playback_channel_delay_ck
        check (listener_delay_ms between 400 and 1500 and listener_delay_ms % 50 = 0)
);

create table playback_item (
    id               uuid         not null,
    channel_id       varchar(48)  not null,
    -- Play order inside the channel. Deferred so a reorder can rewrite positions in any order inside one
    -- transaction (checked at commit).
    position         bigint       not null,
    source           varchar(16)  not null,
    -- The YouTube video id or the upload id.
    source_ref       varchar(64)  not null,
    title            varchar(200) not null,
    duration_ms      integer      not null,
    thumbnail_url    varchar(512),
    added_by_user_id uuid         not null,
    -- The adder's display name when they added it (ruling R17).
    added_by_name    varchar(64)  not null,
    perform          boolean      not null default false,
    created_at       timestamptz  not null,
    constraint playback_item_pk primary key (id),
    constraint playback_item_channel_fk
        foreign key (channel_id) references playback_channel (channel_id) on delete cascade,
    constraint playback_item_position_uq unique (channel_id, position) deferrable initially deferred,
    constraint playback_item_source_ck check (source in ('YOUTUBE', 'UPLOAD')),
    constraint playback_item_duration_ck check (duration_ms between 1000 and 1200000),
    constraint playback_item_perform_ck check (not perform or source = 'UPLOAD')
);
-- An upload deleted: find its items in every channel.
create index playback_item_source_idx on playback_item (source, source_ref);
