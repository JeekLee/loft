package com.jeeklee.loft.identity.api.session;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Immediately closes sockets after an HTTP-session logout. Account deletion uses the durable API event listener. */
@Component
@RequiredArgsConstructor
public class RealtimeLoginRevocation implements SessionLogoutListener {

    private final SocketLogins socketLogins;

    @Override
    public void onLogout(String httpSessionId) {
        socketLogins.closeHttpSession(httpSessionId);
    }
}
