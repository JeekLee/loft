ALTER TABLE loft.playback_item ADD COLUMN lane varchar(16) NOT NULL DEFAULT 'QUEUE';
ALTER TABLE loft.playback_item ADD CONSTRAINT playback_item_lane_check CHECK (lane IN ('QUEUE', 'PLAYLIST'));
ALTER TABLE loft.playback_item ADD CONSTRAINT playback_item_playlist_perform_check CHECK (lane = 'QUEUE' OR NOT perform);
CREATE UNIQUE INDEX playback_item_playlist_source_unique ON loft.playback_item(channel_id, source, source_ref) WHERE lane = 'PLAYLIST';
CREATE INDEX playback_item_lane_position_idx ON loft.playback_item(channel_id, lane, position);
ALTER TABLE loft.playback_channel ADD COLUMN playlist_cursor_item_id uuid;
ALTER TABLE loft.playback_channel ADD COLUMN playlist_cursor_position bigint;
