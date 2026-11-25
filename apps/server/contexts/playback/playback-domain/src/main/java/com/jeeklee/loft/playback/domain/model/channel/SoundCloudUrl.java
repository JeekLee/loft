package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.NonNull;

/** Public track permalinks and short links; network resolution belongs to the metadata adapter. */
public record SoundCloudUrl(@NonNull String value, boolean shortLink) {
    // R18: identical explicit prose delimiters in TypeScript and the shared conformance table.
    private static final Pattern DELIMITERS = Pattern.compile(
            "[\\t\\n\\x0B\\f\\r \\u0085\\u00a0\\u1680\\u2000-\\u200b\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+");
    private static final String LEADING_PUNCTUATION = "(<[{\"'（＜［｛＂＇";
    private static final Pattern TRAILING_PUNCTUATION = Pattern.compile("[.,;:!?)\\]}>\"'，。．、；：！？）］｝〉》」』】＞＂＇]+$");
    private static final Set<String> HOSTS = Set.of("soundcloud.com", "www.soundcloud.com", "m.soundcloud.com");
    private static final Set<String> RESERVED =
            Set.of("sets", "likes", "reposts", "tracks", "albums", "popular-tracks");

    public SoundCloudUrl {
        if (value.length() > 2048) throw invalid();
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

    /** Strict single-URL parsing, including redirect re-validation; never extracts from prose. */
    public static SoundCloudUrl parse(String input) {
        return new SoundCloudUrl(input.strip(), false);
    }

    /** Request input only; redirect targets must use the strict {@link #parse(String)}. */
    public static SoundCloudUrl fromShareText(String input) {
        // Keep the old length bound, but never let strip() add extraction delimiters such as U+001C.
        if (input.strip().length() > 2048) throw invalid();
        for (String part : DELIMITERS.split(input)) {
            String token = part;
            while (!token.isEmpty() && LEADING_PUNCTUATION.indexOf(token.charAt(0)) >= 0) token = token.substring(1);
            token = TRAILING_PUNCTUATION.matcher(token).replaceFirst("");
            if (!token.regionMatches(true, 0, "https://", 0, 8) && !token.regionMatches(true, 0, "http://", 0, 7))
                continue;
            URI uri;
            try {
                uri = URI.create(token);
            } catch (IllegalArgumentException e) {
                continue;
            }
            String host = uri.getHost();
            if (host == null) continue;
            host = host.toLowerCase(Locale.ROOT);
            if (HOSTS.contains(host) || host.equals("on.soundcloud.com")) return parse(token);
        }
        throw invalid();
    }

    private static RuntimeException invalid() {
        return ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
    }
}
