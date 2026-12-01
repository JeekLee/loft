package com.jeeklee.loft.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Raw HTTP against the running server for integration tests that need the real container (cookie attributes,
 * redirects): no redirect following, no cookie jar, every header explicit. Unsafe requests send the
 * double-submit CSRF pair the SPA sends ({@code XSRF-TOKEN} cookie + {@code X-XSRF-TOKEN} header).
 */
public final class LoftHttp {

    public static final String XSRF = "it-xsrf-token";
    public static final String SESSION_COOKIE = "LOFT_SESSION";

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final int port;

    public LoftHttp(int port) {
        this.port = port;
    }

    public HttpResponse<String> get(String path, @Nullable String sessionCookie, String... headers) {
        HttpRequest.Builder request =
                request(path, sessionCookie, false, headers).GET();
        return send(request);
    }

    public HttpResponse<String> send(
            String method, String path, @Nullable String sessionCookie, @Nullable String jsonBody, boolean withXsrf) {
        HttpRequest.Builder request = request(path, sessionCookie, withXsrf)
                .method(
                        method,
                        jsonBody == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofString(jsonBody));
        if (jsonBody != null) {
            request.header("Content-Type", "application/json");
        }
        return send(request);
    }

    /**
     * {@code POST /api/dev/login} (dev/e2e profiles only) and returns the {@code LOFT_SESSION=<value>} pair to send
     * as a {@code Cookie} header.
     */
    public String devLogin(String email, @Nullable String name) {
        return devLogin(email, name, true);
    }

    /**
     * Like {@link #devLogin(String, String)}; with a {@code name} and {@code avatar=false} only the nickname step is
     * done (the avatar step stays open, M2 W4).
     */
    public String devLogin(String email, @Nullable String name, boolean avatar) {
        String body = name == null
                ? "{\"email\":\"" + email + "\"}"
                : "{\"email\":\"" + email + "\",\"name\":\"" + name + "\",\"avatar\":" + avatar + "}";
        HttpResponse<String> response = send("POST", "/api/dev/login", null, body, true);
        if (response.statusCode() != 204) {
            throw new IllegalStateException("dev login failed: " + response.statusCode() + " " + response.body());
        }
        return authCookies(response);
    }

    public static String authCookies(HttpResponse<?> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(header -> header.startsWith("LOFT_ACCESS=")
                        || header.startsWith("LOFT_TEMP=")
                        || header.startsWith("LOFT_REFRESH="))
                .filter(header -> !header.toLowerCase(java.util.Locale.ROOT).contains("max-age=0"))
                .map(header -> header.substring(0, header.indexOf(';')))
                .collect(java.util.stream.Collectors.joining("; "));
    }

    /** Rotate with the identity service so role changes and access expiry are exercised through the real API. */
    public String refresh(String cookies) {
        var response = send("POST", "/api/auth/refresh", cookies, null, true);
        if (response.statusCode() != 204) {
            throw new IllegalStateException("refresh failed: " + response.statusCode() + " " + response.body());
        }
        return authCookies(response);
    }

    /** The full {@code Set-Cookie} header for {@code name}, attributes included. */
    public static Optional<String> setCookie(HttpResponse<?> response, String name) {
        List<String> cookies = response.headers().allValues("Set-Cookie");
        return cookies.stream().filter(c -> c.startsWith(name + "=")).findFirst();
    }

    private HttpRequest.Builder request(
            String path, @Nullable String sessionCookie, boolean withXsrf, String... headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10));
        StringBuilder cookie = new StringBuilder();
        if (sessionCookie != null) {
            cookie.append(sessionCookie);
        }
        if (withXsrf) {
            if (cookie.length() > 0) {
                cookie.append("; ");
            }
            cookie.append("XSRF-TOKEN=").append(XSRF);
            request.header("X-XSRF-TOKEN", XSRF);
            request.header("Origin", "http://localhost:" + port);
        }
        if (cookie.length() > 0) {
            request.header("Cookie", cookie.toString());
        }
        if (headers.length > 0) {
            request.headers(headers);
        }
        return request;
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
