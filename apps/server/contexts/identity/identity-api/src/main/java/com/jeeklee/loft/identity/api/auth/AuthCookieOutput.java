package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.application.dto.*;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.HttpServletResponse;
import java.time.*;

/** Dormant output helper. The cutover caller also regenerates CSRF after successful login/logout. */
public final class AuthCookieOutput {
    private final CookieUtil cookies;
    private final Clock clock;

    public AuthCookieOutput(CookieUtil cookies, Clock clock) {
        this.cookies = cookies;
        this.clock = clock;
    }

    public void formal(HttpServletResponse response, AuthTokens tokens) {
        noStore(response);
        write(response, "ACCESS", tokens.access());
        write(response, "REFRESH", tokens.refresh());
        clear(response, "TEMP");
    }

    public void temporary(HttpServletResponse response, IssuedToken token) {
        noStore(response);
        write(response, "TEMP", token);
        clear(response, "ACCESS");
        clear(response, "REFRESH");
    }

    public void oauth(HttpServletResponse response, String binding) {
        noStore(response);
        response.addHeader(
                "Set-Cookie",
                cookies.create("OAUTH", binding, Duration.ofSeconds(600)).toString());
    }

    public void oauthFinished(HttpServletResponse response) {
        noStore(response);
        clear(response, "OAUTH");
    }

    public void logout(HttpServletResponse response) {
        noStore(response);
        for (String suffix : java.util.List.of("ACCESS", "TEMP", "REFRESH", "OAUTH")) clear(response, suffix);
    }

    private void write(HttpServletResponse response, String suffix, IssuedToken token) {
        Duration remaining = Duration.between(clock.instant(), token.expiresAt());
        if (remaining.isNegative()) remaining = Duration.ZERO;
        response.addHeader(
                "Set-Cookie", cookies.create(suffix, token.value(), remaining).toString());
    }

    private void clear(HttpServletResponse response, String suffix) {
        response.addHeader("Set-Cookie", cookies.clear(suffix).toString());
    }

    private static void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }
}
