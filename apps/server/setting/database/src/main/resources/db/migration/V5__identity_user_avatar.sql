-- identity: the avatar look (M2 W4), one option id per axis of M2a's avatar-manifest.json. All five or none: none
-- until the user finishes the avatar onboarding step. Ids are validated against the manifest on save only; an id a
-- later manifest drops stays stored and is replaced with the manifest default when read (ruling R11).
alter table users
    add column avatar_skin       varchar(32),
    add column avatar_hair_style varchar(32),
    add column avatar_hair_color varchar(32),
    add column avatar_outfit     varchar(32),
    add column avatar_accessory  varchar(32),
    add constraint users_avatar_all_or_none_ck check (
        (avatar_skin is null and avatar_hair_style is null and avatar_hair_color is null and avatar_outfit is null
            and avatar_accessory is null)
        or (avatar_skin is not null and avatar_hair_style is not null and avatar_hair_color is not null
            and avatar_outfit is not null and avatar_accessory is not null));
