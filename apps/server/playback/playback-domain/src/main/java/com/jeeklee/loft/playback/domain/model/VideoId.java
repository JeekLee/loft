package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.regex.Pattern;

/** A YouTube video id: 11 characters of {@code [A-Za-z0-9_-]} ({@code PLY-001} otherwise). */
public record VideoId(String value) {

    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{11}");

    public VideoId {
        if (!FORMAT.matcher(value).matches()) {
            throw ExceptionCreator.create(PlaybackErrorCode.INVALID_YOUTUBE_URL);
        }
    }

    /** The thumbnail every client may load (CSP {@code img-src https://i.ytimg.com}); never a URL a server sent. */
    public String thumbnailUrl() {
        return "https://i.ytimg.com/vi/" + value + "/hqdefault.jpg";
    }

    @Override
    public String toString() {
        return value;
    }
}
