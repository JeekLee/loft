package com.jeeklee.loft.message;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.support.LoftHttp;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** REST helpers for the message ITs: dev logins (e2e profile) and the message endpoints. */
public final class MessageItSupport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final LoftHttp http;

    public MessageItSupport(LoftHttp http) {
        this.http = http;
    }

    public record Login(String cookie, UUID id, String name, String tag) {
        public String handle() {
            return name + "#" + tag;
        }
    }

    public Login login(String email, String name) {
        String cookie = http.devLogin(email, name);
        JsonNode me = json(http.get("/api/me", cookie));
        return new Login(
                cookie,
                UUID.fromString(me.get("id").asText()),
                me.path("nickname").path("name").asText(),
                me.path("nickname").path("tag").asText());
    }

    public HttpResponse<String> send(Login from, UUID to, String body) {
        return send(from, to, body, UUID.randomUUID().toString());
    }

    public HttpResponse<String> send(Login from, UUID to, String body, String clientId) {
        String json;
        try {
            json = JSON.writeValueAsString(
                    java.util.Map.of("recipientId", to.toString(), "body", body, "clientId", clientId));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return http.send("POST", "/api/me/messages", from.cookie(), json, true);
    }

    public JsonNode sent(Login from, UUID to, String body) {
        var response = send(from, to, body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response);
    }

    public HttpResponse<String> read(Login reader, String conversation, String upTo) {
        return http.send(
                "POST",
                "/api/me/conversations/" + conversation + "/read",
                reader.cookie(),
                "{\"upTo\":\"" + upTo + "\"}",
                true);
    }

    public HttpResponse<String> conversations(Login user) {
        return http.get("/api/me/conversations", user.cookie());
    }

    public HttpResponse<String> thread(Login user, String conversation) {
        return http.get("/api/me/conversations/" + conversation + "/messages", user.cookie());
    }

    public HttpResponse<String> withUser(Login user, UUID other) {
        return http.get("/api/me/conversations/with/" + other, user.cookie());
    }

    public HttpResponse<String> recipient(Login user, String handle) {
        return http.get(
                "/api/messages/recipients?handle=" + URLEncoder.encode(handle, StandardCharsets.UTF_8), user.cookie());
    }

    public HttpResponse<String> receive(Login user, String setting) {
        return http.send("PUT", "/api/me/message-settings", user.cookie(), "{\"receive\":\"" + setting + "\"}", true);
    }

    public static JsonNode json(HttpResponse<String> response) {
        try {
            return JSON.readTree(response.body());
        } catch (Exception e) {
            throw new IllegalStateException(response.body(), e);
        }
    }

    public static void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(json(response).get("code").asText()).isEqualTo(code);
    }
}
