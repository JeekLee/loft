package com.jeeklee.loft.playback.infrastructure.youtube;

import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.domain.model.VideoId;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.OptionalLong;

/**
 * {@link YouTubeMetadata} without an API key: oEmbed gives the title only (the adder's browser measures the
 * duration, ruling R10/R22). 400/401/403/404 (unknown, private, embedding disabled) → {@code PLY-002}; other
 * failures → {@code PLY-011}.
 */
final class OEmbedYouTubeMetadata implements YouTubeMetadata {

    private final YouTubeHttp http;
    private final URI oembedUrl;

    OEmbedYouTubeMetadata(YouTubeHttp http, URI oembedUrl) {
        this.http = http;
        this.oembedUrl = oembedUrl;
    }

    @Override
    public VideoInfo lookup(VideoId video) {
        String watch = "https://www.youtube.com/watch?v=" + video.value();
        URI uri = URI.create(oembedUrl + "?url=" + URLEncoder.encode(watch, StandardCharsets.UTF_8) + "&format=json");
        YouTubeHttp.Response response = http.get(uri, "oEmbed");
        int status = response.status();
        if (status == 400 || status == 401 || status == 403 || status == 404) {
            throw YouTubeHttp.notPlayable();
        }
        if (status / 100 != 2) {
            throw YouTubeHttp.unavailable("oEmbed", "HTTP " + status);
        }
        return new VideoInfo(response.body().path("title").asText(""), OptionalLong.empty());
    }
}
