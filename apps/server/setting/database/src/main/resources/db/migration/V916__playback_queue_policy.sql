ALTER TABLE playback_channel ADD COLUMN queue_policy varchar NOT NULL DEFAULT 'ANYONE'
    CHECK (queue_policy IN ('ANYONE', 'OWNER_AND_REGULARS'));
