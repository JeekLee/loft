package com.jeeklee.loft.identity.application.port;

/** Outbound revocation of the sockets admitted by an account or HTTP session. */
public interface SocketLogins {
    /** Deleted account only; ordinary session logout uses closeHttpSession. */
    void closeUser(String userId);

    void closeHttpSession(String sessionId);
}
