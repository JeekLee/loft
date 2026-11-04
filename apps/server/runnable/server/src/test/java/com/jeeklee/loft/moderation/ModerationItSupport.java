package com.jeeklee.loft.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import org.jspecify.annotations.Nullable;

/** Logged-in users and assertions for the moderation integration tests. */
final class ModerationItSupport {

    /** A logged-in account: its session cookie pair and its user id. */
    record Login(String session, String id) {}

    private final LoftHttp http;
    private final UserRepository users;

    ModerationItSupport(LoftHttp http, UserRepository users) {
        this.http = http;
        this.users = users;
    }

    /** Dev login; with a {@code name} the account is onboarded (nickname + avatar). */
    Login login(String email, @Nullable String name) {
        String session = http.devLogin(email, name);
        String id = users.findByGoogleSubject("dev:" + email).orElseThrow().id().value();
        return new Login(session, id);
    }

    static void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }

    static void assertRetryAfterWithin(HttpResponse<String> response, long maxSeconds) {
        assertCode(response, 429, "COM-429");
        long seconds =
                Long.parseLong(response.headers().firstValue("Retry-After").orElseThrow());
        assertThat(seconds).isBetween(1L, maxSeconds);
    }
}
