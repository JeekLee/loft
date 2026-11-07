-- M15: remove upload lyrics (ADR-0023). Recovery requires a pre-deploy database backup.
ALTER TABLE loft.uploads
    DROP CONSTRAINT uploads_lyrics_kind_ck,
    DROP CONSTRAINT uploads_lyrics_none_ck,
    DROP COLUMN lyrics,
    DROP COLUMN lyrics_kind;
