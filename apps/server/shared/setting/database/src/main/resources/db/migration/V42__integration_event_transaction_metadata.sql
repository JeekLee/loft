-- Do not backfill: assigning the migration xid/snapshot to an old event would invent its commit order.
ALTER TABLE loft.integration_event ADD COLUMN producer_xid xid8;
ALTER TABLE loft.integration_event ADD COLUMN producer_snapshot pg_snapshot;
ALTER TABLE loft.integration_event ALTER COLUMN producer_xid SET DEFAULT pg_current_xact_id();
ALTER TABLE loft.integration_event ALTER COLUMN producer_snapshot SET DEFAULT pg_current_snapshot();
