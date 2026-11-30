package com.jeeklee.loft.identity.api.auth;

/** Invoked only after current-family bearer revocation succeeds. */
@FunctionalInterface
public interface LoginLogoutListener {
    void onLogout(String familyId);
}
