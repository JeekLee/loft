package com.jeeklee.loft.library.infrastructure.mapper;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.library.domain.model.track.Cover;
import com.jeeklee.loft.library.domain.model.track.CoverFormat;
import com.jeeklee.loft.library.domain.model.track.SoundCloudTrack;
import com.jeeklee.loft.library.domain.model.track.Track;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.library.infrastructure.entity.SoundCloudTrackJpaEntity;
import com.jeeklee.loft.library.infrastructure.entity.TrackJpaEntity;
import com.jeeklee.loft.library.infrastructure.entity.UploadTrackJpaEntity;
import org.jspecify.annotations.Nullable;

/** Immutable Track hierarchy ↔ joined JPA entities. */
public final class TrackEntityMapper {

    private TrackEntityMapper() {}

    public static SoundCloudTrackJpaEntity toEntity(SoundCloudTrack track) {
        return new SoundCloudTrackJpaEntity(
                track.id().uuid(),
                track.owner().uuid(),
                track.soundCloudId(),
                track.url(),
                track.title(),
                track.artist(),
                track.durationMs(),
                track.artworkUrl(),
                track.playable(),
                track.refreshRevision(),
                track.createdAt());
    }

    public static Track toDomain(TrackJpaEntity row) {
        if (row instanceof UploadTrackJpaEntity upload) return toDomain(upload);
        SoundCloudTrackJpaEntity sc = (SoundCloudTrackJpaEntity) row;
        return new SoundCloudTrack(
                TrackId.of(sc.id()),
                MemberId.of(sc.ownerId()),
                sc.soundCloudId(),
                sc.url(),
                sc.title(),
                sc.artist(),
                sc.durationMs(),
                sc.artworkUrl(),
                sc.playable(),
                sc.refreshRevision(),
                sc.createdAt());
    }

    public static UploadTrackJpaEntity toEntity(UploadTrack upload) {
        Cover cover = upload.cover();
        return new UploadTrackJpaEntity(
                upload.id().uuid(),
                upload.owner().uuid(),
                upload.title(),
                upload.durationMs(),
                upload.sizeBytes(),
                cover == null ? null : cover.format(),
                cover == null ? 0 : cover.sizeBytes(),
                cover == null ? null : cover.token(),
                upload.audio().encoderDelaySamples(),
                upload.audio().encoderPaddingSamples(),
                upload.createdAt());
    }

    private static @Nullable Cover cover(UploadTrackJpaEntity row) {
        CoverFormat format = row.coverFormat();
        String token = row.coverToken();
        return format == null || token == null ? null : new Cover(format, row.coverBytes(), token);
    }

    public static UploadTrack toDomain(UploadTrackJpaEntity row) {
        return new UploadTrack(
                TrackId.of(row.id()),
                MemberId.of(row.ownerId()),
                new TrackTitle(row.title()),
                new AudioFacts(row.durationMs(), row.encoderDelaySamples(), row.encoderPaddingSamples()),
                row.sizeBytes(),
                cover(row),
                row.createdAt());
    }
}
