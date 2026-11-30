-- Immutable beginning of an aggregate; created_at advances with its latest message.
ALTER TABLE loft.notification ADD COLUMN message_started_at timestamptz;
UPDATE loft.notification SET message_started_at=created_at WHERE kind='MESSAGE_RECEIVED';
CREATE INDEX notification_message_read_boundary_idx ON loft.notification(recipient_id,actor_id,read_at)
 WHERE kind='MESSAGE_RECEIVED' AND read_at IS NOT NULL;

-- A stage belongs to a friendship generation, not to the time its alert was written.
ALTER TABLE loft.notification ADD COLUMN perform_friendship_started_at timestamptz;
