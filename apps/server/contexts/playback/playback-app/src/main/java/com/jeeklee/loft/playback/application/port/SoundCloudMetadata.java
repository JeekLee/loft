package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import org.jspecify.annotations.Nullable;

/** Public oEmbed metadata, including resolution of one SoundCloud short-link redirect. */
public interface SoundCloudMetadata {
    TrackInfo lookup(SoundCloudUrl url);

    record TrackInfo(
            String id,
            String permalink,
            String title,
            String author,
            @Nullable String thumbnailUrl) {}
}
