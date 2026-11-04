package com.jeeklee.loft.upload.infrastructure.persistence;

import com.jeeklee.loft.upload.domain.model.AudioFacts;
import com.jeeklee.loft.upload.domain.model.Cover;
import com.jeeklee.loft.upload.domain.model.CoverFormat;
import com.jeeklee.loft.upload.domain.model.Lyrics;
import com.jeeklee.loft.upload.domain.model.MemberId;
import com.jeeklee.loft.upload.domain.model.Upload;
import com.jeeklee.loft.upload.domain.model.UploadId;
import com.jeeklee.loft.upload.domain.model.UploadTitle;
import org.jspecify.annotations.Nullable;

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
                cover == null ? null : cover.token(),
                upload.audio().encoderDelaySamples(),
                upload.audio().encoderPaddingSamples(),
                upload.createdAt());
    }

    private static @Nullable Cover cover(UploadJpaEntity row) {
        CoverFormat format = row.coverFormat();
        String token = row.coverToken();
        return format == null || token == null ? null : new Cover(format, row.coverBytes(), token);
    }

    static Upload toDomain(UploadJpaEntity row) {
        return new Upload(
                UploadId.of(row.id()),
                MemberId.of(row.ownerId()),
                new UploadTitle(row.title()),
                new AudioFacts(row.durationMs(), row.encoderDelaySamples(), row.encoderPaddingSamples()),
                row.sizeBytes(),
                new Lyrics(row.lyrics(), row.lyricsKind()),
                cover(row),
                row.createdAt());
    }
}
