-- ADR-0035: uploaded music belongs to library. Object keys and shared storage tables stay unchanged.
ALTER TABLE loft.uploads RENAME TO library_tracks;
ALTER TABLE loft.library_tracks RENAME CONSTRAINT uploads_pk TO library_tracks_pk;
ALTER TABLE loft.library_tracks RENAME CONSTRAINT uploads_duration_ck TO library_tracks_duration_ck;
ALTER TABLE loft.library_tracks RENAME CONSTRAINT uploads_size_ck TO library_tracks_size_ck;
ALTER TABLE loft.library_tracks RENAME CONSTRAINT uploads_cover_ck TO library_tracks_cover_ck;
ALTER TABLE loft.library_tracks RENAME CONSTRAINT uploads_encoder_ck TO library_tracks_encoder_ck;
ALTER INDEX loft.uploads_owner_idx RENAME TO library_tracks_owner_idx;
