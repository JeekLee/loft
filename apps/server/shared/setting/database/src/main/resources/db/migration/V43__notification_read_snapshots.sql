-- Earlier candidate images must drain message deliveries before this upgrade. Production before PR 13 has none.
-- Their original transaction visibility cannot be reconstructed from a publication timestamp.
-- Quiesce producers/readers and drain first; stabilize both sides of the snapshot cutover before checking.
LOCK TABLE loft.notification IN ACCESS EXCLUSIVE MODE;
LOCK TABLE loft.integration_event IN SHARE MODE;
DO $$ BEGIN
 IF EXISTS (
  SELECT 1 FROM loft.integration_event e JOIN loft.integration_event_delivery d USING(event_id)
  WHERE d.consumer_id IN ('notification.message-sent','notification.conversation-read')
   AND d.status <> 'COMPLETED'
 ) THEN
  RAISE EXCEPTION 'Drain legacy notification message/read deliveries with compatible consumers before V43; never discard pending rows';
 END IF;
END $$;

ALTER TABLE loft.notification ADD COLUMN message_producer_xid xid8;
ALTER TABLE loft.notification ALTER COLUMN message_producer_xid SET DEFAULT pg_current_xact_id();
ALTER TABLE loft.notification ADD COLUMN read_xid xid8;
ALTER TABLE loft.notification ADD COLUMN read_snapshot pg_snapshot;

-- Preserve older SQL: first ID reads that update only read_at still capture the actual reader transaction snapshot.
CREATE FUNCTION loft.notification_capture_read_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF OLD.read_at IS NULL AND NEW.read_at IS NOT NULL THEN
  IF NEW.read_xid IS NULL THEN NEW.read_xid := pg_current_xact_id(); END IF;
  IF NEW.read_snapshot IS NULL THEN NEW.read_snapshot := pg_current_snapshot(); END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER notification_read_snapshot BEFORE UPDATE OF read_at ON loft.notification
 FOR EACH ROW EXECUTE FUNCTION loft.notification_capture_read_snapshot();
