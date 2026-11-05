package com.jeeklee.loft.playback.infrastructure.soundcloud;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Public endpoints; shortUrl is a transport override for hermetic tests only. */
@ConfigurationProperties("loft.playback.soundcloud")
public record SoundCloudProperties(
        @DefaultValue("https://soundcloud.com/oembed") URI oembedUrl,
        @DefaultValue("https://on.soundcloud.com") URI shortUrl,
        @DefaultValue("3s") Duration timeout) {}
