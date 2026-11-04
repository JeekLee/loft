package com.jeeklee.loft.identity.api.security;

/**
 * Hook for other modules into a logout: {@code POST /api/logout} and {@code DELETE /api/me}, both through {@link
 * SessionLogout}. Called with the id of the HTTP session that was logged out, <em>after</em> it is invalidated (the
 * session no longer exists). Must be idempotent: the same id may be reported more than once. Unlike a generic
 * Spring {@code LogoutHandler} bean (which runs before the invalidation), only beans of this type are called here.
 * The realtime adapter uses it to close that session's sockets.
 */
@FunctionalInterface
public interface SessionLogoutListener {

    void onLogout(String httpSessionId);
}
