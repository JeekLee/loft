-- H1 R12: receipts commit with each admin-path add; a final marker stops all future seeding.
CREATE TABLE loft.hall_playlist_seeds (
    seed_key text PRIMARY KEY,
    completed_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE loft.hall_playlist_seed_receipts (
    seed_key text NOT NULL,
    video_id text NOT NULL,
    outcome text NOT NULL CHECK (outcome IN ('added', 'skipped')),
    attempted_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (seed_key, video_id)
);
