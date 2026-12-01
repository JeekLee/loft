package com.jeeklee.loft.identity.api.auth;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Fixed SPA targets must stay relative even when ForwardedHeaderFilter wraps sendRedirect. */
final class LoginRedirects {
    private LoginRedirects() {}

    static void send(HttpServletResponse response, String target) throws IOException {
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader("Location", target);
        response.flushBuffer();
    }
}
