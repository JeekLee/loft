package com.jeeklee.loft.playback.infrastructure.youtube;

import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code loft.playback.youtube.*} (ruling R10).
 *
 * @param apiKey the YouTube Data API v3 key ({@code LOFT_YOUTUBE_API_KEY}); empty = oEmbed plus the adder's
 *     measured duration. A secret: only in {@code infra/.env.prod} and the VM's env file, never logged
 * @param apiUrl the Data API base (tests point it at a fake server)
 * @param oembedUrl the oEmbed endpoint (tests point it at a fake server)
 * @param timeout connect and response timeout of one lookup
 */
@ConfigurationProperties("loft.playback.youtube")
public record YouTubeProperties(
        @Nullable String apiKey,

        @DefaultValue("https://www.googleapis.com/youtube/v3")
        URI apiUrl,

        @DefaultValue("https://www.youtube.com/oembed") URI oembedUrl,
        @DefaultValue("3s") Duration timeout) {

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String toString() {
        return "YouTubeProperties[apiKey=" + (hasApiKey() ? "<set>" : "<none>") + ", apiUrl=" + apiUrl + ", oembedUrl="
                + oembedUrl + ", timeout=" + timeout + "]";
    }
}
