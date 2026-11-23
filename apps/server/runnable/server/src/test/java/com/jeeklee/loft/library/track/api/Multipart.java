package com.jeeklee.loft.library.track.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.jspecify.annotations.Nullable;

/** A multipart/form-data body built by hand (what a browser's FormData sends), and a raw sender for upload ITs. */
final class Multipart {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final String boundary = "----loft-it-boundary-7f3a";
    private final ByteArrayOutputStream body = new ByteArrayOutputStream();

    Multipart file(String name, String filename, String contentType, byte[] content) {
        line("--" + boundary);
        line("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename + "\"");
        line("Content-Type: " + contentType);
        line("");
        body.writeBytes(content);
        line("");
        return this;
    }

    /** A text field without a Content-Type, as browsers send them (UTF-8). */
    Multipart field(String name, String value) {
        line("--" + boundary);
        line("Content-Disposition: form-data; name=\"" + name + "\"");
        line("");
        line(value);
        return this;
    }

    HttpResponse<String> send(int port, String method, String path, @Nullable String sessionCookie, boolean xsrf) {
        line("--" + boundary + "--");
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        StringBuilder cookie = new StringBuilder(sessionCookie == null ? "" : sessionCookie);
        if (xsrf) {
            cookie.append(cookie.length() > 0 ? "; " : "").append("XSRF-TOKEN=it-xsrf-token");
            request.header("X-XSRF-TOKEN", "it-xsrf-token");
        }
        if (cookie.length() > 0) {
            request.header("Cookie", cookie.toString());
        }
        try {
            return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    static HttpResponse<byte[]> getBytes(int port, String pathAndQuery, String... headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery))
                .timeout(Duration.ofSeconds(10))
                .GET();
        if (headers.length > 0) {
            request.headers(headers);
        }
        try {
            return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void line(String text) {
        body.writeBytes(text.getBytes(StandardCharsets.UTF_8));
        body.writeBytes(new byte[] {'\r', '\n'});
    }
}
