-- upload (M5 P2): each person's mp3 library and the queue of stored objects to remove. Runs with search_path = loft.
-- Took V9, the next free version at rebase (parallel rule 2; was the temporary V901 while M5 P2 was in progress).
-- Owners are referenced by id only (identity's users.id value; no foreign key across BCs).

create table uploads (
    id                      uuid         not null,
    owner_id                uuid         not null,
    -- 1-100 code points after trimming (varchar counts characters).
    title                   varchar(100) not null,
    duration_ms             bigint       not null,
    -- The mp3's size; at most 20 MiB.
    size_bytes              bigint       not null,
    -- At most 10,000 code points; empty when lyrics_kind = 'NONE'.
    lyrics                  text         not null,
    lyrics_kind             varchar(8)   not null,
    -- Null when there is no cover. The object key is covers/<id>-<cover_token>.<jpg|png|webp>; every stored cover gets
    -- a new token, so a key is never reused (a queued removal can never hit a newer cover).
    cover_format            varchar(8),
    cover_bytes             bigint       not null,
    cover_token             varchar(16),
    -- From the LAME/Xing tag when present (M6 start alignment).
    encoder_delay_samples   integer,
    encoder_padding_samples integer,
    created_at              timestamptz  not null,
    constraint uploads_pk primary key (id),
    constraint uploads_duration_ck check (duration_ms > 0),
    constraint uploads_size_ck check (size_bytes between 1 and 20971520),
    constraint uploads_lyrics_kind_ck check (lyrics_kind in ('NONE', 'TEXT', 'LRC')),
    constraint uploads_lyrics_none_ck check (lyrics_kind <> 'NONE' or lyrics = ''),
    constraint uploads_cover_ck check (
        (cover_format is null and cover_bytes = 0 and cover_token is null)
        or (cover_format in ('JPEG', 'PNG', 'WEBP') and cover_bytes between 1 and 2097152
            and cover_token ~ '^[0-9a-f]{16}$')),
    constraint uploads_encoder_ck check ((encoder_delay_samples is null) = (encoder_padding_samples is null))
);
-- "My uploads" (newest first) and the per-owner quota sum.
create index uploads_owner_idx on uploads (owner_id, created_at desc);

-- Object keys whose objects must go (deleted uploads, replaced covers, objects of a failed upload). Rows are written
-- in the transaction that made the removal safe and deleted once the object store confirmed it.
create table upload_object_removals (
    object_key varchar(200) not null,
    queued_at  timestamptz  not null default now(),
    constraint upload_object_removals_pk primary key (object_key)
);
