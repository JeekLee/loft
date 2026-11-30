-- Permanent fences for delayed notification deliveries. Account identifiers are never reused.
CREATE TABLE loft.notification_deleted_user (
 user_id uuid PRIMARY KEY, deleted_at timestamptz NOT NULL DEFAULT now()
);

-- Internal stage-generation time; the public payload and stage best-effort transport stay unchanged.
ALTER TABLE loft.notification ADD COLUMN perform_changed_at timestamptz NOT NULL DEFAULT clock_timestamp();

-- A batched takedown can arrive before its sends; retain only IDs and the neutral replacement.
CREATE TABLE loft.notification_redacted_message (message_id varchar(36) PRIMARY KEY, preview text NOT NULL);
