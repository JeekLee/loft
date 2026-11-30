package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Only the bearer family; account deletion remains owned by AccountDeletedListener. */
@Component
@RequiredArgsConstructor
public class RealtimeLoginRevocation implements LoginLogoutListener {
    private final SocketLogins socketLogins;

    public void onLogout(String familyId) {
        socketLogins.closeFamily(familyId);
    }
}
