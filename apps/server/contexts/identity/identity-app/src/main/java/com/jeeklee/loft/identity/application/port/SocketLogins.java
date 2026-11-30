package com.jeeklee.loft.identity.application.port;

/** Outbound revocation of sockets admitted by an account or refresh family. */
public interface SocketLogins {
    /** Deleted account only; ordinary family logout uses closeFamily. */
    void closeUser(String userId);

    void closeFamily(String familyId);
}
