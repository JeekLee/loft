package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Public track permalinks and short links; network resolution belongs to the metadata adapter. */
public record SoundCloudUrl(String value, boolean shortLink) {
    private static final Pattern URL_TOKEN =
            Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern SOUNDCLOUD_HOST = Pattern.compile(
            "^https?://(?:[^/?#@]*@)?(?:soundcloud\\.com|www\\.soundcloud\\.com|m\\.soundcloud\\.com|on\\.soundcloud\\.com)(?=[:/?#]|$)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_PUNCTUATION = Pattern.compile("[.,;:!?)\\]}>\"'，。．、；：！？）］｝〉》」』】＞＂＇]+$");
    private static final Set<String> HOSTS = Set.of("soundcloud.com", "www.soundcloud.com", "m.soundcloud.com");
    private static final Set<String> RESERVED =
            Set.of("sets", "likes", "reposts", "tracks", "albums", "popular-tracks");

    public SoundCloudUrl {
        // Bound the entire share text before extraction, keeping the existing input limit.
        if (value.length() > 2048) throw invalid();
        value = extract(value);
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
        String host = uri.getHost();
        String path = uri.getRawPath();
        if (!"https".equalsIgnoreCase(uri.getScheme())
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

    private static String extract(String input) {
        var tokens = URL_TOKEN.matcher(input);
        while (tokens.find()) {
            String token = TRAILING_PUNCTUATION.matcher(tokens.group()).replaceFirst("");
            // Scan whole tokens: another host's path/query must not expose an embedded SoundCloud URL.
            if (SOUNDCLOUD_HOST.matcher(token).find()) return token;
        }
        throw invalid();
    }

    private static RuntimeException invalid() {
        return ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
    }
}
