CREATE TABLE loft.integration_event (
 event_id uuid PRIMARY KEY, name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
 schema_version int NOT NULL CHECK (schema_version > 0), payload jsonb NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
 occurred_at timestamptz NOT NULL, correlation_id varchar(128), ordering_key varchar(240), key_sequence bigint,
 created_at timestamptz NOT NULL DEFAULT now(), completed_at timestamptz,
 CHECK ((ordering_key IS NULL) = (key_sequence IS NULL)), CHECK (key_sequence > 0),
 UNIQUE (ordering_key, key_sequence)
);
CREATE TABLE loft.integration_event_consumer (
 consumer_id varchar(160) PRIMARY KEY, event_name varchar(160) NOT NULL,
 registered_at timestamptz NOT NULL DEFAULT now(), retired_at timestamptz
);
CREATE TABLE loft.integration_event_delivery (
 event_id uuid NOT NULL REFERENCES loft.integration_event, consumer_id varchar(160) NOT NULL REFERENCES loft.integration_event_consumer,
 status varchar(16) NOT NULL CHECK (status IN ('PENDING','IN_FLIGHT','RETRY','COMPLETED','FAILED')),
 attempts int NOT NULL DEFAULT 0 CHECK (attempts >= 0), next_attempt_at timestamptz NOT NULL DEFAULT now(),
 lease_until timestamptz, lease_token uuid, last_error_code varchar(120), completed_at timestamptz,
 PRIMARY KEY (event_id, consumer_id)
);
CREATE TABLE loft.integration_event_key (
 ordering_key varchar(240) PRIMARY KEY, last_sequence bigint NOT NULL CHECK (last_sequence > 0)
);
CREATE TABLE loft.integration_event_receipt (
 consumer_id varchar(160) NOT NULL, event_id uuid NOT NULL, processed_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY (consumer_id, event_id)
);
-- Internal manual redelivery audit survives cleanup; no payload or free-form exception text.
CREATE TABLE loft.integration_event_redelivery (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, event_id uuid NOT NULL, consumer_id varchar(160) NOT NULL,
 actor varchar(160) NOT NULL, reason varchar(500) NOT NULL, requested_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX integration_event_delivery_due_idx ON loft.integration_event_delivery(status, next_attempt_at);
CREATE INDEX integration_event_delivery_lease_idx ON loft.integration_event_delivery(lease_until) WHERE status = 'IN_FLIGHT';
CREATE INDEX integration_event_key_sequence_idx ON loft.integration_event(ordering_key, key_sequence);
CREATE INDEX integration_event_cleanup_idx ON loft.integration_event(completed_at) WHERE completed_at IS NOT NULL;
CREATE INDEX integration_event_receipt_cleanup_idx ON loft.integration_event_receipt(processed_at);
