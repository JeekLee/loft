-- Storage infrastructure owns these journals; upload rows stay in uploads until PR B.
ALTER TABLE upload_object_removals RENAME TO storage_object_removals;
ALTER TABLE storage_object_removals RENAME CONSTRAINT upload_object_removals_pk TO storage_object_removals_pk;

ALTER TABLE image_write_intents RENAME TO storage_write_intents;
ALTER TABLE storage_write_intents RENAME CONSTRAINT image_write_intents_pkey TO storage_write_intents_pkey;
ALTER INDEX image_write_intents_started_idx RENAME TO storage_write_intents_started_idx;
