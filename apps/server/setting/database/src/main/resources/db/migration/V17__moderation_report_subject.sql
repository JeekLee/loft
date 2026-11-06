-- NULL subject_kind on existing rows means MEMBER. No cross-BC foreign keys.
ALTER TABLE loft.reports ADD COLUMN subject_kind varchar(16),
    ADD COLUMN subject_studio_id varchar(36),
    ADD COLUMN subject_photo_version bigint;
ALTER TABLE loft.reports ADD CONSTRAINT reports_subject_check CHECK (COALESCE((
    (subject_kind IS NULL AND subject_studio_id IS NULL AND subject_photo_version IS NULL)
    OR (subject_kind = 'MEMBER' AND subject_studio_id IS NULL AND subject_photo_version IS NULL)
    OR (subject_kind = 'DOOR_PHOTO' AND subject_studio_id IS NOT NULL AND subject_photo_version IS NOT NULL AND subject_photo_version > 0)
), false));
