package com.jeeklee.loft.library.infrastructure.persistence;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.library.domain.model.track.Cover;
import com.jeeklee.loft.library.domain.model.track.CoverFormat;
import com.jeeklee.loft.library.domain.model.track.Track;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import org.jspecify.annotations.Nullable;

/** {@link Track} ↔ {@link TrackJpaEntity}. */
final class TrackEntityMapper {

    private TrackEntityMapper() {}

    static TrackJpaEntity toEntity(Track upload) {
        Cover cover = upload.cover();
        return new TrackJpaEntity(
                upload.id().uuid(),
                upload.owner().uuid(),
                upload.title().value(),
                upload.durationMs(),
                upload.sizeBytes(),
                cover == null ? null : cover.format(),
                cover == null ? 0 : cover.sizeBytes(),
                cover == null ? null : cover.token(),
                upload.audio().encoderDelaySamples(),
                upload.audio().encoderPaddingSamples(),
                upload.createdAt());
    }

    private static @Nullable Cover cover(TrackJpaEntity row) {
        CoverFormat format = row.coverFormat();
        String token = row.coverToken();
        return format == null || token == null ? null : new Cover(format, row.coverBytes(), token);
    }

    static Track toDomain(TrackJpaEntity row) {
        return new Track(
                TrackId.of(row.id()),
                MemberId.of(row.ownerId()),
                new TrackTitle(row.title()),
                new AudioFacts(row.durationMs(), row.encoderDelaySamples(), row.encoderPaddingSamples()),
                row.sizeBytes(),
                cover(row),
                row.createdAt());
    }
}
