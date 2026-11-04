package com.jeeklee.loft.upload.infrastructure.persistence;

import com.jeeklee.loft.upload.domain.model.AudioFacts;
import com.jeeklee.loft.upload.domain.model.Cover;
import com.jeeklee.loft.upload.domain.model.Lyrics;
import com.jeeklee.loft.upload.domain.model.MemberId;
import com.jeeklee.loft.upload.domain.model.Upload;
import com.jeeklee.loft.upload.domain.model.UploadId;
import com.jeeklee.loft.upload.domain.model.UploadTitle;

/** {@link Upload} ↔ {@link UploadJpaEntity}. */
final class UploadEntityMapper {

    private UploadEntityMapper() {}

    static UploadJpaEntity toEntity(Upload upload) {
        Cover cover = upload.cover();
        return new UploadJpaEntity(
                upload.id().uuid(),
                upload.owner().uuid(),
                upload.title().value(),
                upload.durationMs(),
                upload.sizeBytes(),
                upload.lyrics().text(),
                upload.lyrics().kind(),
                cover == null ? null : cover.format(),
                cover == null ? 0 : cover.sizeBytes(),
                upload.audio().encoderDelaySamples(),
                upload.audio().encoderPaddingSamples(),
                upload.createdAt());
    }

    static Upload toDomain(UploadJpaEntity row) {
        return new Upload(
                UploadId.of(row.id()),
                MemberId.of(row.ownerId()),
                new UploadTitle(row.title()),
                new AudioFacts(row.durationMs(), row.encoderDelaySamples(), row.encoderPaddingSamples()),
                row.sizeBytes(),
                new Lyrics(row.lyrics(), row.lyricsKind()),
                row.coverFormat() == null ? null : new Cover(row.coverFormat(), row.coverBytes()),
                row.createdAt());
    }
}
