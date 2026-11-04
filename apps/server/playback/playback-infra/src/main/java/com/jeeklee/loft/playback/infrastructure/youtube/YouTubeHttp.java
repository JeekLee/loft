package com.jeeklee.loft.playback.infrastructure.youtube;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * One GET to YouTube with a hard timeout, read as JSON. Failures become {@code PLY-011} without the request URI
 * or the original exception (the URI carries the API key; nothing of it may reach a log or a response).
 */
final class YouTubeHttp {

    /** YouTube's answers are a few KB; anything bigger is not one of them. */
    private static final int MAX_BODY_BYTES = 1024 * 1024;

    private static final System.Logger LOG = System.getLogger(YouTubeHttp.class.getName());

    private final HttpClient client;
    private final Duration timeout;
    private final ObjectMapper json = new ObjectMapper();

    YouTubeHttp(Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** A response: its status and, for 2xx, its JSON body (null otherwise). */
    record Response(int status, JsonNode body) {}

    Response get(URI uri, String what) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() / 100 != 2) {
                    return new Response(response.statusCode(), json.missingNode());
                }
                byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
                if (bytes.length > MAX_BODY_BYTES) {
                    throw unavailable(what, "oversized body");
                }
                return new Response(response.statusCode(), json.readTree(bytes));
            }
        } catch (IOException e) {
            // Timeouts, refused connections, broken JSON. Only the exception type is logged (never the URI).
            throw unavailable(what, e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(what, "interrupted");
        }
    }

    static RuntimeException unavailable(String what, String reason) {
        LOG.log(System.Logger.Level.WARNING, "YouTube " + what + " unavailable: " + reason);
        return ExceptionCreator.create(PlaybackErrorCode.YOUTUBE_UNAVAILABLE);
    }

    static RuntimeException notPlayable() {
        return ExceptionCreator.create(PlaybackErrorCode.VIDEO_NOT_PLAYABLE);
    }
}
