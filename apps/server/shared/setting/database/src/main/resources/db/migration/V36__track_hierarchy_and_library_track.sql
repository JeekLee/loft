-- ADR-0036: preserve upload and bag identities, split Track data from library membership.
ALTER TABLE loft.library_tracks RENAME TO upload_tracks;
ALTER TABLE loft.upload_tracks RENAME CONSTRAINT library_tracks_pk TO upload_tracks_pk;
ALTER TABLE loft.upload_tracks RENAME CONSTRAINT library_tracks_duration_ck TO upload_tracks_duration_ck;
ALTER TABLE loft.upload_tracks RENAME CONSTRAINT library_tracks_size_ck TO upload_tracks_size_ck;
ALTER TABLE loft.upload_tracks RENAME CONSTRAINT library_tracks_cover_ck TO upload_tracks_cover_ck;
ALTER TABLE loft.upload_tracks RENAME CONSTRAINT library_tracks_encoder_ck TO upload_tracks_encoder_ck;
ALTER INDEX loft.library_tracks_owner_idx RENAME TO upload_tracks_owner_idx;

-- Match the former owner-scoped read-time reconciliation before copying bag rows.
-- The existing item FK cascades memberships for missing or differently owned uploads.
DELETE FROM loft.library_item i
 WHERE i.source='UPLOAD' AND NOT EXISTS (
  SELECT 1 FROM loft.upload_tracks u WHERE u.id=i.upload_id AND u.owner_id::text=i.owner_id
 );

CREATE TABLE loft.tracks (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL, kind varchar(16) NOT NULL CHECK(kind IN ('UPLOAD','SOUNDCLOUD')),
 title text NOT NULL, artist text, duration_ms bigint NOT NULL CHECK(duration_ms > 0), created_at timestamptz NOT NULL,
 UNIQUE(id,owner_id)
);
CREATE INDEX tracks_owner_idx ON loft.tracks(owner_id,created_at DESC);
INSERT INTO loft.tracks(id,owner_id,kind,title,duration_ms,created_at)
 SELECT id,owner_id,'UPLOAD',title,duration_ms,created_at FROM loft.upload_tracks;
ALTER TABLE loft.upload_tracks ADD CONSTRAINT upload_tracks_track_fk FOREIGN KEY(id) REFERENCES loft.tracks(id) ON DELETE CASCADE;
ALTER TABLE loft.upload_tracks DROP COLUMN owner_id, DROP COLUMN title, DROP COLUMN duration_ms, DROP COLUMN created_at;

CREATE TABLE loft.soundcloud_tracks (
 id uuid PRIMARY KEY REFERENCES loft.tracks(id) ON DELETE CASCADE,
 -- The composite FK verifies the duplicate owner; the unique constraint enforces per-user dedupe.
 owner_id uuid NOT NULL, soundcloud_id varchar(100) NOT NULL, url text NOT NULL, artwork_url text,
 playable boolean NOT NULL, refresh_revision bigint NOT NULL DEFAULT 0 CHECK(refresh_revision >= 0),
 FOREIGN KEY(id,owner_id) REFERENCES loft.tracks(id,owner_id) ON DELETE CASCADE,
 UNIQUE(owner_id,soundcloud_id)
);
CREATE TEMPORARY TABLE soundcloud_track_mapping ON COMMIT DROP AS
 SELECT id AS library_track_id, gen_random_uuid() AS track_id FROM loft.library_item WHERE source='SOUNDCLOUD';
INSERT INTO loft.tracks(id,owner_id,kind,title,artist,duration_ms,created_at)
 SELECT m.track_id,i.owner_id::uuid,'SOUNDCLOUD',i.title,i.artist,i.duration_ms,i.created_at
 FROM loft.library_item i JOIN soundcloud_track_mapping m ON i.id=m.library_track_id;
INSERT INTO loft.soundcloud_tracks(id,owner_id,soundcloud_id,url,artwork_url,playable,refresh_revision)
 SELECT m.track_id,i.owner_id::uuid,i.track_id,i.url,i.artwork_url,i.playable,i.refresh_revision
 FROM loft.library_item i JOIN soundcloud_track_mapping m ON i.id=m.library_track_id;

CREATE TABLE loft.library_tracks (
 id uuid PRIMARY KEY, owner_id varchar(36) NOT NULL,
 track_id uuid NOT NULL REFERENCES loft.tracks(id) ON DELETE CASCADE,
 created_at timestamptz NOT NULL, UNIQUE(owner_id,track_id)
);
CREATE INDEX library_tracks_track_idx ON loft.library_tracks(track_id);
INSERT INTO loft.library_tracks(id,owner_id,track_id,created_at)
 SELECT i.id,i.owner_id,CASE WHEN i.source='UPLOAD' THEN i.upload_id ELSE m.track_id END,i.created_at
 FROM loft.library_item i LEFT JOIN soundcloud_track_mapping m ON i.id=m.library_track_id;
-- Uploads not yet observed by the former lazy reconciliation receive a bag identity now.
INSERT INTO loft.library_tracks(id,owner_id,track_id,created_at)
 SELECT gen_random_uuid(),t.owner_id::text,t.id,t.created_at FROM loft.tracks t
 WHERE t.kind='UPLOAD' AND NOT EXISTS (SELECT 1 FROM loft.library_tracks l WHERE l.track_id=t.id);
ALTER TABLE loft.library_membership DROP CONSTRAINT library_membership_item_id_fkey;
ALTER TABLE loft.library_membership RENAME COLUMN item_id TO library_track_id;
ALTER TABLE loft.library_membership ADD CONSTRAINT library_membership_library_track_fk
 FOREIGN KEY(library_track_id) REFERENCES loft.library_tracks(id) ON DELETE CASCADE;
DROP TABLE loft.library_item;
