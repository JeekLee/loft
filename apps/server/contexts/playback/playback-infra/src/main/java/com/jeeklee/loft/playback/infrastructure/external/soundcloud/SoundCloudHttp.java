package com.jeeklee.loft.playback.infrastructure.external.soundcloud;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.infrastructure.exception.SanitizedUpstreamFailure;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * One GET to SoundCloud with a hard timeout, read as JSON. Failures become {@code PLY-015};
 * logs contain only the failure type, never the pasted link or response body.
 */
public final class SoundCloudHttp {

    /** SoundCloud's answers are a few KB; anything bigger is not one of them. */
    private static final int MAX_BODY_BYTES = 1024 * 1024;

    /** Reads bodies off the caller's thread so the caller can stop waiting at the deadline. */
    private static final Executor READERS = Executors.newVirtualThreadPerTaskExecutor();

    private static final System.Logger LOG = System.getLogger(SoundCloudHttp.class.getName());

    private final HttpClient client;
    private final Duration timeout;
    private final ObjectMapper json = new ObjectMapper();

    public SoundCloudHttp(Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** A response: its status and, for 2xx, its JSON body (a missing node otherwise). */
    record Response(int status, JsonNode body, String location) {}

    /**
     * One GET whose whole exchange — headers and body — must finish within the timeout (review P4 M7: the request
     * timeout alone stops at the headers, a slow-dripping body could hold the caller much longer).
     */
    Response get(URI uri, String what) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Accept", "application/json")
                .GET()
                .build();
        long deadline = System.nanoTime() + timeout.toNanos();
        CompletableFuture<HttpResponse<InputStream>> sent =
                client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        HttpResponse<InputStream> response;
        try {
            response = sent.get(remaining(deadline), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            sent.cancel(true);
            throw unavailable(what, e);
        } catch (ExecutionException e) {
            throw unavailable(what, e.getCause() == null ? e : e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(what, e);
        }
        InputStream body = response.body();
        if (response.statusCode() / 100 != 2) {
            closeQuietly(body);
            return new Response(
                    response.statusCode(),
                    json.missingNode(),
                    response.headers().firstValue("Location").orElse(""));
        }
        CompletableFuture<byte[]> read = CompletableFuture.supplyAsync(() -> readCapped(body), READERS);
        try {
            byte[] bytes = read.get(remaining(deadline), TimeUnit.NANOSECONDS);
            return new Response(response.statusCode(), json.readTree(bytes), "");
        } catch (TimeoutException e) {
            throw unavailable(what, e);
        } catch (ExecutionException e) {
            throw unavailable(what, e.getCause() == null ? e : e.getCause());
        } catch (IOException e) {
            // Broken JSON. Only the exception type is logged (never the URI).
            throw unavailable(what, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(what, e);
        } finally {
            // Unblocks a reader still waiting for a dripping body.
            closeQuietly(body);
        }
    }

    private static byte[] readCapped(InputStream body) {
        try {
            byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                throw new UncheckedIOException(new IOException("oversized body"));
            }
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static long remaining(long deadline) {
        return Math.max(0, deadline - System.nanoTime());
    }

    private static void closeQuietly(InputStream body) {
        try {
            body.close();
        } catch (IOException e) {
            // Nothing to do: the response is abandoned.
        }
    }

    static RuntimeException unavailable(String what, Throwable cause) {
        LOG.log(
                System.Logger.Level.WARNING,
                "SoundCloud " + what + " unavailable: " + cause.getClass().getSimpleName());
        return ExceptionCreator.create(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE, new SanitizedUpstreamFailure(cause));
    }

    static RuntimeException unavailable(String what, String reason) {
        LOG.log(System.Logger.Level.WARNING, "SoundCloud " + what + " unavailable: " + reason);
        return ExceptionCreator.create(PlaybackErrorCode.SOUNDCLOUD_UNAVAILABLE);
    }

    static RuntimeException notPlayable() {
        return ExceptionCreator.create(PlaybackErrorCode.INVALID_SOUNDCLOUD_URL);
    }
}
