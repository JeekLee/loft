package com.jeeklee.loft.playback.infrastructure.youtube;

import com.fasterxml.jackson.databind.JsonNode;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.domain.model.VideoId;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.OptionalLong;

/**
 * {@link YouTubeMetadata} over the Data API v3 ({@code videos.list?part=snippet,contentDetails,status}): title,
 * ISO-8601 duration, {@code status.embeddable} and the age restriction
 * ({@code contentDetails.contentRating.ytRating == ytAgeRestricted}). No item, not embeddable, not public or
 * unlisted, or age-restricted → {@code PLY-002}. A refused key or quota (4xx other than 404), 5xx or a timeout →
 * {@code PLY-011}.
 */
final class DataApiYouTubeMetadata implements YouTubeMetadata {

    private final YouTubeHttp http;
    private final URI apiUrl;
    private final String apiKey;

    DataApiYouTubeMetadata(YouTubeHttp http, URI apiUrl, String apiKey) {
        this.http = http;
        this.apiUrl = apiUrl;
        this.apiKey = apiKey;
    }

    @Override
    public VideoInfo lookup(VideoId video) {
        URI uri = URI.create(apiUrl.toString().replaceAll("/+$", "") + "/videos?part=snippet,contentDetails,status&id="
                + video.value() + "&key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8));
        YouTubeHttp.Response response = http.get(uri, "Data API");
        if (response.status() == 404) {
            throw YouTubeHttp.notPlayable();
        }
        if (response.status() / 100 != 2) {
            throw YouTubeHttp.unavailable("Data API", "HTTP " + response.status());
        }
        JsonNode item = response.body().path("items").path(0);
        if (item.isMissingNode() || !video.value().equals(item.path("id").asText())) {
            throw YouTubeHttp.notPlayable();
        }
        JsonNode status = item.path("status");
        String privacy = status.path("privacyStatus").asText("public");
        if (!status.path("embeddable").asBoolean(false) || privacy.equals("private")) {
            throw YouTubeHttp.notPlayable();
        }
        JsonNode details = item.path("contentDetails");
        if ("ytAgeRestricted"
                .equals(details.path("contentRating").path("ytRating").asText())) {
            throw YouTubeHttp.notPlayable();
        }
        return new VideoInfo(item.path("snippet").path("title").asText(""), duration(details.path("duration")));
    }

    /** ISO-8601 ({@code PT4M13S}, {@code P0D} for live); unreadable → 0, which the service refuses as PLY-003. */
    private static OptionalLong duration(JsonNode value) {
        try {
            return OptionalLong.of(Duration.parse(value.asText("")).toMillis());
        } catch (DateTimeParseException e) {
            return OptionalLong.of(0);
        }
    }
}
