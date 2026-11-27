package com.jeeklee.loft.identity.api.session;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.port.SocketLogins;
import org.junit.jupiter.api.Test;

class RealtimeLoginRevocationTest {
    @Test
    void logoutRevokesOnlyItsHttpSession() {
        var sockets = mock(SocketLogins.class);
        new RealtimeLoginRevocation(sockets).onLogout("session-1");
        verify(sockets).closeHttpSession("session-1");
        verifyNoMoreInteractions(sockets);
    }
}
