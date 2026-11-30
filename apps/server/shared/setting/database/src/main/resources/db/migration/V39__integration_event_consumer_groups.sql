-- Additive: old images can read/write the existing consumer table unchanged.
ALTER TABLE loft.integration_event_consumer ADD COLUMN ordering_group varchar(160);
ALTER TABLE loft.integration_event_consumer ADD CONSTRAINT integration_event_group_nonblank
 CHECK (ordering_group IS NULL OR btrim(ordering_group) <> '');
CREATE UNIQUE INDEX integration_event_group_subscription_idx
 ON loft.integration_event_consumer(ordering_group,event_name) WHERE ordering_group IS NOT NULL;

