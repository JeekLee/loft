package com.jeeklee.loft.identity.application.port;

/** Outbound revocation of the sockets admitted by an account or HTTP session. */
public interface SocketLogins {
    void closeUser(String userId);

    void closeHttpSession(String sessionId);
}
