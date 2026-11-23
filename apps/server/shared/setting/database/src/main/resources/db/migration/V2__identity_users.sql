-- identity: Loft accounts (one per Google subject). Runs with search_path = loft (Flyway default-schema).
create table users (
    id             varchar(36)  not null,
    google_subject varchar(255) not null,
    email          varchar(320) not null,
    role           varchar(16)  not null,
    -- Nickname: shown name, its lowercase comparison key and the 4-digit tag; all three or none (before onboarding).
    nickname_name  varchar(64),
    nickname_key   varchar(64),
    nickname_tag   char(4),
    created_at     timestamptz  not null,
    last_login_at  timestamptz  not null,
    -- Optimistic lock: a save from a stale read fails instead of silently overwriting a newer one.
    version        bigint       not null,
    constraint users_pk primary key (id),
    constraint users_google_subject_uk unique (google_subject),
    -- (name key, tag) is unique across users. NULLs are distinct, so users without a nickname never clash.
    -- UserRepositoryImpl translates a violation of this constraint (by name) into NicknameAlreadyTakenException.
    constraint users_nickname_uk unique (nickname_key, nickname_tag),
    constraint users_role_ck check (role in ('USER', 'ADMIN')),
    constraint users_nickname_tag_ck check (nickname_tag ~ '^[0-9]{4}$'),
    constraint users_nickname_all_or_none_ck check (
        (nickname_name is null and nickname_key is null and nickname_tag is null)
        or (nickname_name is not null and nickname_key is not null and nickname_tag is not null))
);
