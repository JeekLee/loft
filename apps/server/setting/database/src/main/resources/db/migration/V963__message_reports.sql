-- M22 ruling R26: a reported 쪽지 is kept with its report. The message BC hands moderation a snapshot (message id,
-- conversation id, body as sent, sent time; the sender is target_id), so the evidence outlives the message's 90-day
-- purge and the sender's account deletion (reports are never cascaded). Ids are opaque strings, no cross-BC keys.
-- Placeholder version V963: the orchestrator renumbers it to the next free version before merge.
ALTER TABLE loft.reports ADD COLUMN subject_message_id varchar(36),
    ADD COLUMN subject_conversation_id varchar(36),
    ADD COLUMN subject_message_body varchar(2000),
    ADD COLUMN subject_message_sent_at timestamptz;

ALTER TABLE loft.reports DROP CONSTRAINT reports_subject_check;
ALTER TABLE loft.reports ADD CONSTRAINT reports_subject_check CHECK (COALESCE((
    (subject_kind IS NULL AND subject_studio_id IS NULL AND subject_photo_version IS NULL)
    OR (subject_kind = 'MEMBER' AND subject_studio_id IS NULL AND subject_photo_version IS NULL)
    OR (subject_kind = 'DOOR_PHOTO' AND subject_studio_id IS NOT NULL AND subject_photo_version IS NOT NULL AND subject_photo_version > 0)
    OR (subject_kind = 'MESSAGE' AND subject_studio_id IS NULL AND subject_photo_version IS NULL)
), false));

-- The snapshot exists exactly for message reports: all four columns, or none.
ALTER TABLE loft.reports ADD CONSTRAINT reports_message_snapshot_check CHECK (COALESCE((
    (subject_kind = 'MESSAGE' AND subject_message_id IS NOT NULL AND subject_conversation_id IS NOT NULL
        AND subject_message_body IS NOT NULL AND char_length(subject_message_body) > 0
        AND subject_message_sent_at IS NOT NULL)
    OR (subject_kind IS DISTINCT FROM 'MESSAGE' AND subject_message_id IS NULL AND subject_conversation_id IS NULL
        AND subject_message_body IS NULL AND subject_message_sent_at IS NULL)
), false));
