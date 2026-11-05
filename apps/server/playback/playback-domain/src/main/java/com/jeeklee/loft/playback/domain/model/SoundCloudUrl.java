package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

/** Public track permalinks and short links; network resolution belongs to the metadata adapter. */
public record SoundCloudUrl(String value, boolean shortLink) {
    private static final Set<String> HOSTS = Set.of("soundcloud.com", "www.soundcloud.com", "m.soundcloud.com");
    private static final Set<String> RESERVED =
            Set.of("sets", "likes", "reposts", "tracks", "albums", "popular-tracks");

    public SoundCloudUrl {
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
        String host = uri.getHost();
        String path = uri.getRawPath();
        if (value.length() > 2048
                || !"https".equalsIgnoreCase(uri.getScheme())
                || host == null
                || path == null
                || uri.getUserInfo() != null
                || uri.getPort() != -1) {
            throw invalid();
        }
        host = host.toLowerCase(Locale.ROOT);
        String query = uri.getRawQuery();
        if (query != null && query.toLowerCase(Locale.ROOT).contains("secret_token")) {
            throw invalid();
        }
        shortLink = host.equals("on.soundcloud.com");
        if (shortLink) {
            if (!path.matches("/[A-Za-z0-9_-]+")) throw invalid();
            value = "https://on.soundcloud.com" + path;
        } else {
            if (!HOSTS.contains(host) || !path.matches("/[A-Za-z0-9_-]+/[A-Za-z0-9_-]+")) throw invalid();
            String[] segments = path.substring(1).split("/");
            if (RESERVED.contains(segments[0].toLowerCase(Locale.ROOT))
                    || RESERVED.contains(segments[1].toLowerCase(Locale.ROOT))) throw invalid();
            value = "https://soundcloud.com" + path;
        }
        if (value.length() > 512) throw invalid();
    }

    public static SoundCloudUrl parse(String input) {
        return new SoundCloudUrl(input.strip(), false);
    }

    private static RuntimeException invalid() {
        return ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
    }
}
