package com.jeeklee.loft.identity.api.auth;

/** Exposes only whether completion issued cookies, keeping application DTOs behind the BC API. */
public final class AuthIssuanceOutcome {
    private AuthIssuanceOutcome() {}

    public static boolean issued(Object result) {
        return result instanceof com.jeeklee.loft.identity.application.dto.AvatarCompletion completion
                && completion.tokens() != null;
    }
}
