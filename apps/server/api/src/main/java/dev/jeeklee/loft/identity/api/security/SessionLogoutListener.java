package dev.jeeklee.loft.identity.api.security;

/**
 * Hook for other modules into {@code POST /api/logout}: called with the id of the HTTP session being logged out,
 * before it is invalidated. {@link SecurityConfig} adds every bean of this type to the logout (and nothing else,
 * unlike a generic Spring {@code LogoutHandler} bean). The realtime adapter uses it to close that session's sockets.
 */
@FunctionalInterface
public interface SessionLogoutListener {

    void onLogout(String httpSessionId);
}
