ALTER TABLE studio ADD COLUMN announcements_revision bigint NOT NULL DEFAULT 0 CHECK (announcements_revision >= 0);
CREATE TABLE studio_announcement (
    id uuid PRIMARY KEY,
    studio_id varchar(36) NOT NULL REFERENCES studio(id) ON DELETE CASCADE,
    title varchar(40) NOT NULL CHECK (char_length(title) BETWEEN 1 AND 40),
    body varchar(300) NOT NULL CHECK (char_length(body) <= 300),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz,
    pinned boolean NOT NULL,
    taken_down_at timestamptz,
    version bigint NOT NULL CHECK (version >= 0),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CHECK (ends_at IS NULL OR ends_at > starts_at)
);
CREATE INDEX studio_announcement_read_idx ON studio_announcement (studio_id, ends_at, taken_down_at);
CREATE INDEX studio_announcement_retention_idx ON studio_announcement ((coalesce(taken_down_at, ends_at)));
