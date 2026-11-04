package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Reads the video id out of a pasted YouTube link ({@code PLY-001} when it is not one). Accepted shapes:
 * {@code youtube.com/watch?v=<id>} (also {@code www.}, {@code m.}, {@code music.}), {@code youtu.be/<id>},
 * {@code youtube.com/shorts/<id>}, {@code youtube.com/embed/<id>} (also {@code youtube-nocookie.com}); http or
 * https, the scheme may be left out. Other query parameters ({@code t=}, {@code list=}, {@code si=}) are ignored.
 */
public final class YouTubeUrl {

    /** Longer input is not a link anyone pasted; refuse it before parsing. */
    static final int MAX_LENGTH = 2_048;

    private static final Set<String> WATCH_HOSTS =
            Set.of("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com");
    private static final Set<String> EMBED_HOSTS = Set.of(
            "youtube.com", "www.youtube.com", "m.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com");
    private static final Set<String> SHORT_HOSTS = Set.of("youtu.be", "www.youtu.be");

    private YouTubeUrl() {}

    public static VideoId parse(String input) {
        return find(input).orElseThrow(() -> ExceptionCreator.create(PlaybackErrorCode.INVALID_YOUTUBE_URL));
    }

    private static Optional<VideoId> find(String input) {
        String text = input.strip();
        if (text.isEmpty() || text.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        if (!text.contains("://")) {
            text = "https://" + text;
        }
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        String path = uri.getPath();
        if (scheme == null || host == null || path == null || uri.getUserInfo() != null) {
            return Optional.empty();
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            return Optional.empty();
        }
        host = host.toLowerCase(Locale.ROOT);
        if (SHORT_HOSTS.contains(host)) {
            return segment(path, "/");
        }
        if (WATCH_HOSTS.contains(host) && path.equals("/watch")) {
            return queryValue(uri.getRawQuery(), "v").flatMap(YouTubeUrl::videoId);
        }
        if (WATCH_HOSTS.contains(host) && path.startsWith("/shorts/")) {
            return segment(path, "/shorts/");
        }
        if (EMBED_HOSTS.contains(host) && path.startsWith("/embed/")) {
            return segment(path, "/embed/");
        }
        return Optional.empty();
    }

    /** The path segment right after {@code prefix}, which must be the whole rest of the path (a trailing / is ok). */
    private static Optional<VideoId> segment(String path, String prefix) {
        if (!path.startsWith(prefix)) {
            return Optional.empty();
        }
        String rest = path.substring(prefix.length());
        if (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        return videoId(rest);
    }

    private static Optional<String> queryValue(String rawQuery, String name) {
        if (rawQuery == null) {
            return Optional.empty();
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(name)) {
                return Optional.of(pair.substring(eq + 1));
            }
        }
        return Optional.empty();
    }

    private static Optional<VideoId> videoId(String candidate) {
        try {
            return Optional.of(new VideoId(candidate));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
