package com.jeeklee.loft.shared.support.security.spi;

import jakarta.servlet.http.HttpServletRequest;

/** Account decisions belong to the owning BC; mechanisms must not cache them in the session. */
public interface AccountSecurityPolicy {
    /** Throws an AbstractException when the current request must stop. */
    void checkRequest(String principalName, HttpServletRequest request);
    /** Returns the current account id, or throws when a socket cannot be admitted. */
    String requireRealtimeAccount(String principalName);

    boolean isRealtimeAccountValid(String userId);
}
