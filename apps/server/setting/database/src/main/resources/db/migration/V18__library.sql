-- M14: personal bag library (ADR-0022). No foreign keys to another BC.
CREATE TABLE loft.library_owner (owner_id varchar(36) PRIMARY KEY);
CREATE TABLE loft.library_folder (
 id uuid PRIMARY KEY, owner_id varchar(36) NOT NULL, parent_id uuid,
 name varchar(80) NOT NULL, depth integer NOT NULL CHECK(depth BETWEEN 1 AND 10), created_at timestamptz NOT NULL,
 UNIQUE(owner_id,id),
 FOREIGN KEY(owner_id,parent_id) REFERENCES loft.library_folder(owner_id,id) DEFERRABLE INITIALLY DEFERRED
);
CREATE UNIQUE INDEX library_folder_sibling_name ON loft.library_folder(owner_id,parent_id,name) WHERE parent_id IS NOT NULL;
CREATE UNIQUE INDEX library_folder_root_name ON loft.library_folder(owner_id,name) WHERE parent_id IS NULL;
CREATE TABLE loft.library_item (
 id uuid PRIMARY KEY, owner_id varchar(36) NOT NULL, source varchar(16) NOT NULL CHECK(source IN ('UPLOAD','SOUNDCLOUD')),
 upload_id uuid, track_id varchar(100), url text, title text NOT NULL, artist text, duration_ms integer NOT NULL,
 artwork_url text, playable boolean NOT NULL, created_at timestamptz NOT NULL,
 refresh_revision bigint NOT NULL DEFAULT 0 CHECK (refresh_revision >= 0),
 UNIQUE(owner_id,track_id), UNIQUE(owner_id,upload_id),
 CHECK((source='UPLOAD' AND upload_id IS NOT NULL AND track_id IS NULL) OR
       (source='SOUNDCLOUD' AND upload_id IS NULL AND track_id IS NOT NULL AND url IS NOT NULL))
);
CREATE TABLE loft.library_membership (
 item_id uuid NOT NULL REFERENCES loft.library_item(id) ON DELETE CASCADE,
 folder_id uuid NOT NULL REFERENCES loft.library_folder(id) ON DELETE CASCADE,
 created_at timestamptz NOT NULL, PRIMARY KEY(item_id,folder_id)
);
CREATE INDEX library_item_owner ON loft.library_item(owner_id);
CREATE INDEX library_membership_folder ON loft.library_membership(folder_id);
