package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.NonNull;

/**
 * Where a timeline plays: {@code studio:<studioId>} (public {@code studio:public-1}, {@code studio:public-2},
 * allocated {@code studio:<uuid>}) or {@code hall} (the ground floor outside the studios). Floors 2 and up have no
 * channel. A malformed value is {@code PLY-010}.
 */
public record ChannelId(@NonNull String value) {

    public static final ChannelId HALL = new ChannelId("hall");

    /** A studio id as the studio BC spells them: {@code public-<n>} or a UUID (at most 36 characters). */
    private static final Pattern STUDIO_ID = Pattern.compile("[A-Za-z0-9-]{1,36}");

    private static final String HALL_VALUE = "hall";
    private static final String STUDIO_PREFIX = "studio:";

    public ChannelId {
        boolean valid = value.equals(HALL_VALUE)
                || (value.startsWith(STUDIO_PREFIX)
                        && STUDIO_ID
                                .matcher(value.substring(STUDIO_PREFIX.length()))
                                .matches());
        if (!valid) {
            throw ExceptionCreator.create(PlaybackErrorCode.CHANNEL_NOT_FOUND);
        }
    }

    /** The channel of studio {@code studioId}. */
    public static ChannelId studio(String studioId) {
        return new ChannelId(STUDIO_PREFIX + studioId);
    }

    public ChannelKind kind() {
        return isHall() ? ChannelKind.PLAYLIST : ChannelKind.QUEUE;
    }

    public boolean isHall() {
        return value.equals(HALL_VALUE);
    }

    /** The studio id of a studio channel, empty for the hall. */
    public Optional<String> studioId() {
        return isHall() ? Optional.empty() : Optional.of(value.substring(STUDIO_PREFIX.length()));
    }

    @Override
    public String toString() {
        return value;
    }
}
