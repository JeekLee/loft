package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.VideoId;
import java.util.OptionalLong;

/**
 * What YouTube says about a video (ruling R10). With an API key: the Data API v3 (title, duration, embeddable, age
 * restriction). Without: oEmbed (title only; the adder's browser measures the duration). Unknown, private, not
 * embeddable or age-restricted videos are {@code PLY-002}; YouTube unreachable (3 s timeout, 5xx) is
 * {@code PLY-011}.
 */
public interface YouTubeMetadata {

    VideoInfo lookup(VideoId video);

    /**
     * A playable video.
     *
     * @param durationMs known with the Data API, empty with oEmbed
     */
    record VideoInfo(String title, OptionalLong durationMs) {}
}
