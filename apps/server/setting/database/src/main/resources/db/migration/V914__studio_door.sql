ALTER TABLE studio ADD COLUMN plate_color varchar(16),
    ADD COLUMN door_intro varchar(80) NOT NULL DEFAULT '',
    ADD COLUMN door_photo_key varchar(255),
    ADD COLUMN door_photo_version bigint NOT NULL DEFAULT 0,
    ADD CONSTRAINT studio_plate_color_ck CHECK (plate_color IN ('VIOLET','MINT','AMBER','PINK','SKY','ORANGE','LEAF','BONE')),
    ADD CONSTRAINT studio_photo_version_ck CHECK (door_photo_version >= 0);

-- Nontransactional sequence: failed commits never recycle a key still queued for deletion.
CREATE SEQUENCE studio_door_photo_versions;

-- Write-ahead recovery survives a failed studio transaction and a failed best-effort cleanup enqueue.
-- Successful writes remove this intent atomically with the studio reference; in-flight writes hold its row lock.
CREATE TABLE image_write_intents (
    object_key varchar(255) PRIMARY KEY,
    started_at timestamptz NOT NULL
);
CREATE INDEX image_write_intents_started_idx ON image_write_intents (started_at);
