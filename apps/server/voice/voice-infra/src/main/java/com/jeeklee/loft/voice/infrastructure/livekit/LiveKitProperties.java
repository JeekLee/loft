package com.jeeklee.loft.voice.infrastructure.livekit;

import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * LiveKit connection settings ({@code loft.voice.livekit.*}). Bound and checked only when {@code
 * loft.features.voice=true} ({@code VoiceInfraConfig}); then a missing or malformed value stops the server at startup
 * with the property's name (never its value). Production values come from {@code LOFT_VOICE_LIVEKIT_*} in the env
 * file; the {@code dev} profile points at {@code infra/compose.dev.yml}'s LiveKit.
 *
 * @param url the URL clients connect to ({@code ws://} or {@code wss://}), returned with every token
 * @param apiUrl where the server calls LiveKit's API ({@code http(s)://}); empty = {@code url} with {@code ws} → {@code
 *     http}
 * @param apiKey the API key (also the JWT issuer); never logged
 * @param apiSecret the API secret that signs tokens; never logged
 * @param tokenTtl how long a join token is valid (10 min; LiveKit refreshes it on a live connection, V1 report)
 */
@ConfigurationProperties("loft.voice.livekit")
public record LiveKitProperties(
        String url,
        @Nullable String apiUrl,
        String apiKey,
        String apiSecret,
        @DefaultValue("10m") Duration tokenTtl) {

    static final String PREFIX = "loft.voice.livekit.";

    public LiveKitProperties {
        url = require(url, "url");
        apiKey = require(apiKey, "api-key");
        apiSecret = require(apiSecret, "api-secret");
        String scheme = scheme(url, "url");
        if (!scheme.equals("ws") && !scheme.equals("wss")) {
            throw new IllegalArgumentException(PREFIX + "url must be a ws:// or wss:// URL");
        }
        if (apiUrl != null && apiUrl.isBlank()) {
            apiUrl = null;
        }
        if (apiUrl != null) {
            String apiScheme = scheme(apiUrl, "api-url");
            if (!apiScheme.equals("http") && !apiScheme.equals("https")) {
                throw new IllegalArgumentException(PREFIX + "api-url must be an http:// or https:// URL");
            }
        }
        if (tokenTtl.isNegative() || tokenTtl.isZero()) {
            throw new IllegalArgumentException(PREFIX + "token-ttl must be positive");
        }
    }

    /** The server API base URL: {@code apiUrl}, else {@code url} with {@code ws(s)} → {@code http(s)}. */
    public String serverApiUrl() {
        if (apiUrl != null) {
            return apiUrl;
        }
        return url.replaceFirst("(?i)^ws", "http");
    }

    /** Key and secret masked: this record may end up in a log or an error message. */
    @Override
    public String toString() {
        return "LiveKitProperties[url=" + url + ", apiUrl=" + apiUrl + ", apiKey=***, apiSecret=***, tokenTtl="
                + tokenTtl + "]";
    }

    private static String require(@Nullable String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    PREFIX + name + " must be set when loft.features.voice=true (LOFT_VOICE_LIVEKIT_*)");
        }
        return value.trim();
    }

    private static String scheme(String value, String name) {
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException e) {
            uri = null;
        }
        if (uri == null || uri.getScheme() == null || uri.getHost() == null) {
            throw new IllegalArgumentException(PREFIX + name + " must be an absolute URL");
        }
        return uri.getScheme().toLowerCase(Locale.ROOT);
    }
}
