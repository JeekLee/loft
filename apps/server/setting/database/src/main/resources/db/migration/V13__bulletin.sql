-- Bulletin owns announcements and a single last-seen timestamp per member; no cross-BC foreign keys.
CREATE TABLE loft.bulletin_notice (
    id varchar(36) PRIMARY KEY,
    title varchar(60) NOT NULL CHECK (char_length(title) BETWEEN 1 AND 60),
    body varchar(2000) NOT NULL CHECK (char_length(body) BETWEEN 1 AND 2000),
    pinned boolean NOT NULL,
    author_id varchar(36),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX bulletin_notice_order_idx ON loft.bulletin_notice (pinned DESC, created_at DESC);
CREATE TABLE loft.bulletin_reader (
    user_id varchar(36) PRIMARY KEY,
    last_seen_at timestamptz
);
