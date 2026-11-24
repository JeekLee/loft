package com.jeeklee.loft.playback.infrastructure.external.soundcloud;

import com.fasterxml.jackson.databind.JsonNode;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** No API key and no implicit redirects. One bounded request per step, as with SoundCloud oEmbed. */
public final class OEmbedSoundCloudMetadata implements SoundCloudMetadata {
    private static final Pattern TRACK = Pattern.compile("^https?://api\\.soundcloud\\.com/tracks/([0-9]{1,20})$");
    private static final Pattern IFRAME_SRC =
            Pattern.compile("<iframe\\b[^>]*?\\bsrc\\s*=\\s*([\"'])(.*?)\\1", Pattern.CASE_INSENSITIVE);
    private final SoundCloudHttp http;
    private final URI oembedUrl;
    private final URI shortUrl;

    public OEmbedSoundCloudMetadata(SoundCloudHttp http, URI oembedUrl, URI shortUrl) {
        this.http = http;
        this.oembedUrl = oembedUrl;
        this.shortUrl = shortUrl;
    }

    @Override
    public TrackInfo lookup(SoundCloudUrl input) {
        SoundCloudUrl canonical = input;
        if (input.shortLink()) {
            URI request = URI.create(shortUrl + URI.create(input.value()).getRawPath());
            SoundCloudHttp.Response response = http.get(request, "short link");
            if (response.status() / 100 == 5) throw SoundCloudHttp.unavailable("short link", "upstream error");
            if (response.status() / 100 != 3 || response.location().isEmpty()) throw SoundCloudHttp.notPlayable();
            canonical = SoundCloudUrl.parse(response.location());
            if (canonical.shortLink()) throw SoundCloudHttp.notPlayable();
        }
        URI request = URI.create(
                oembedUrl + "?format=json&url=" + URLEncoder.encode(canonical.value(), StandardCharsets.UTF_8));
        SoundCloudHttp.Response response = http.get(request, "oEmbed");
        if (response.status() == 400
                || response.status() == 401
                || response.status() == 403
                || response.status() == 404) {
            throw SoundCloudHttp.notPlayable();
        }
        if (response.status() / 100 != 2) throw SoundCloudHttp.unavailable("oEmbed", "upstream error");
        JsonNode body = response.body();
        String id = trackId(body.path("html").asText(""));
        String thumbnail = body.path("thumbnail_url").asText("");
        // Keep response-controlled strings within the persisted column size.
        if (thumbnail.length() > 512) thumbnail = "";
        return new TrackInfo(
                id,
                canonical.value(),
                body.path("title").asText(""),
                body.path("author_name").asText(""),
                thumbnail.isEmpty() ? null : thumbnail);
    }

    private static String trackId(String html) {
        Matcher iframe = IFRAME_SRC.matcher(html);
        if (!iframe.find()) throw SoundCloudHttp.notPlayable();
        try {
            String query = URI.create(iframe.group(2).replace("&amp;", "&")).getRawQuery();
            if (query == null) throw SoundCloudHttp.notPlayable();
            for (String parameter : query.split("&")) {
                if (!parameter.startsWith("url=")) continue;
                // HTML itself is not URL-encoded (for example width="100%").
                String trackUrl = URLDecoder.decode(parameter.substring(4), StandardCharsets.UTF_8);
                Matcher track = TRACK.matcher(trackUrl);
                if (!track.matches()) throw SoundCloudHttp.notPlayable();
                return track.group(1);
            }
        } catch (IllegalArgumentException e) {
            throw SoundCloudHttp.notPlayable();
        }
        throw SoundCloudHttp.notPlayable();
    }
}
