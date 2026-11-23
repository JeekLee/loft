package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One song in a channel: a studio queue entry or a hall playlist entry ({@code playback_item}).
 *
 * @param position sort key inside the channel (unique per channel); smaller plays first
 * @param sourceRef the SoundCloud numeric track id, {@link UploadId} value
 * @param title shown title, 1–200 code points
 * @param thumbnailUrl public SoundCloud thumbnail
 * @param sourceUrl canonical SoundCloud permalink for the credit link; null for other sources
 * @param addedByName the adder's display name when they added it (ruling R17: renames do not follow)
 * @param perform an M6 perform song: an uploaded mp3 only ({@code PLY-008})
 */
@CheckReturnValue
public record QueueItem(
        ItemId id,
        ChannelId channelId,
        long position,
        ItemSource source,
        String sourceRef,
        String title,
        SongDuration duration,
        @Nullable String thumbnailUrl,
        MemberId addedBy,
        String addedByName,
        boolean perform,
        Instant createdAt,
        @Nullable String sourceUrl,
        Lane lane) {

    public QueueItem(
            ItemId id,
            ChannelId channelId,
            long position,
            ItemSource source,
            String sourceRef,
            String title,
            SongDuration duration,
            @Nullable String thumbnailUrl,
            MemberId addedBy,
            String addedByName,
            boolean perform,
            Instant createdAt) {
        this(
                id,
                channelId,
                position,
                source,
                sourceRef,
                title,
                duration,
                thumbnailUrl,
                addedBy,
                addedByName,
                perform,
                createdAt,
                null);
    }

    public QueueItem(
            ItemId id,
            ChannelId channelId,
            long position,
            ItemSource source,
            String sourceRef,
            String title,
            SongDuration duration,
            @Nullable String thumbnailUrl,
            MemberId addedBy,
            String addedByName,
            boolean perform,
            Instant createdAt,
            @Nullable String sourceUrl) {
        this(
                id,
                channelId,
                position,
                source,
                sourceRef,
                title,
                duration,
                thumbnailUrl,
                addedBy,
                addedByName,
                perform,
                createdAt,
                sourceUrl,
                Lane.QUEUE);
    }

    public QueueItem withLane(Lane value) {
        return new QueueItem(
                id,
                channelId,
                position,
                source,
                sourceRef,
                title,
                duration,
                thumbnailUrl,
                addedBy,
                addedByName,
                perform,
                createdAt,
                sourceUrl,
                value);
    }

    public static final int MAX_TITLE_CODE_POINTS = 200;
    public static final int MAX_NAME_CODE_POINTS = 64;

    public QueueItem {
        Objects.requireNonNull(lane, "lane");
        if (lane == Lane.PLAYLIST && perform) {
            throw ExceptionCreator.create(PlaybackErrorCode.PLAYLIST_PERFORM);
        }
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(channelId, "channelId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(duration, "duration");
        Objects.requireNonNull(addedBy, "addedBy");
        Objects.requireNonNull(createdAt, "createdAt");
        if (sourceRef.isBlank()) {
            throw new IllegalArgumentException("sourceRef must not be blank");
        }
        if (title.isBlank() || title.codePointCount(0, title.length()) > MAX_TITLE_CODE_POINTS) {
            throw new IllegalArgumentException("title must be 1-" + MAX_TITLE_CODE_POINTS + " code points");
        }
        if (addedByName.isBlank() || addedByName.codePointCount(0, addedByName.length()) > MAX_NAME_CODE_POINTS) {
            throw new IllegalArgumentException("addedByName must be 1-" + MAX_NAME_CODE_POINTS + " code points");
        }
        if (perform && source != ItemSource.UPLOAD) {
            throw ExceptionCreator.create(PlaybackErrorCode.PERFORM_NEEDS_UPLOAD);
        }
    }

    /** {@code raw} stripped and cut to {@link #MAX_TITLE_CODE_POINTS}; {@code fallback} when nothing is left. */
    public static String title(String raw, String fallback) {
        String stripped = raw.strip();
        if (stripped.isEmpty()) {
            return fallback;
        }
        if (stripped.codePointCount(0, stripped.length()) <= MAX_TITLE_CODE_POINTS) {
            return stripped;
        }
        return stripped.substring(0, stripped.offsetByCodePoints(0, MAX_TITLE_CODE_POINTS))
                .strip();
    }

    public QueueItem withPosition(long newPosition) {
        return new QueueItem(
                id,
                channelId,
                newPosition,
                source,
                sourceRef,
                title,
                duration,
                thumbnailUrl,
                addedBy,
                addedByName,
                perform,
                createdAt,
                sourceUrl,
                lane);
    }

    public boolean addedBy(MemberId member) {
        return addedBy.equals(member);
    }
}
