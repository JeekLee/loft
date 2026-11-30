package com.jeeklee.loft.identity.application.enums;

/** Internal fixed diagnostics; never include state, binding, verifier or provider text. */
public enum OAuthContextResult {
    OK,
    MISSING,
    BINDING,
    STATE
}
