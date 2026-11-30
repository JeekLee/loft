package com.jeeklee.loft.shared.support.security.utils;

import jakarta.servlet.http.*;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseCookie;

/** Host-only cookie names and symmetric issue/delete attributes; HTTP mode is explicit for dev/e2e. */
public final class CookieUtil {
    private final boolean secure;

    public CookieUtil(boolean secure) {
        this.secure = secure;
    }

    public String name(String suffix) {
        if (!java.util.Set.of("ACCESS", "REFRESH", "TEMP", "OAUTH").contains(suffix))
            throw new IllegalArgumentException("Unknown auth cookie");
        return (secure ? "__Host-LOFT_" : "LOFT_") + suffix;
    }

    public ResponseCookie create(String suffix, String value, Duration lifetime) {
        return ResponseCookie.from(name(suffix), value)
                .path("/")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .maxAge(lifetime)
                .build();
    }

    public ResponseCookie clear(String suffix) {
        return create(suffix, "", Duration.ZERO);
    }

    public @Nullable String read(HttpServletRequest request, String suffix) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        String value = null;
        for (Cookie cookie : cookies)
            if (cookie.getName().equals(name(suffix))) {
                if (value != null) throw new IllegalArgumentException("Duplicate auth cookie");
                value = cookie.getValue();
            }
        return value;
    }
}
