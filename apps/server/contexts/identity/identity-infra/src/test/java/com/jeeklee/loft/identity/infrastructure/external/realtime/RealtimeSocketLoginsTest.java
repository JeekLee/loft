package com.jeeklee.loft.identity.infrastructure.external.realtime;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSendOverflow;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class RealtimeSocketLoginsTest {
    @Test
    void repeatedAndAbsentUserRevocationsAreHarmlessAndKeepTheCloseCode() throws Exception {
        var connections = new RealtimeConnections(
                RealtimeConnections.SendLimits.from(RealtimeProperties.defaults()),
                new RealtimeConnections.CloseThreads(Runnable::run),
                RealtimeSendOverflow.CLOSE);
        var sockets = new RealtimeSocketLogins(connections);
        var socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn("socket-1");
        when(socket.getAttributes())
                .thenReturn(Map.of(
                        RealtimeSessionAttributes.USER_ID,
                        "user-1",
                        RealtimeSessionAttributes.HTTP_SESSION_ID,
                        "session-1"));
        when(socket.isOpen()).thenReturn(true);
        connections.register(socket);
        sockets.closeUser("absent");
        verify(socket, never()).close(any());
        sockets.closeUser("user-1");
        org.assertj.core.api.Assertions.assertThat(connections.closeCause(socket))
                .isEqualTo(RealtimeConnections.CloseCause.SUBJECT_REMOVED);
        connections.closeUser("user-1");
        sockets.closeUser("user-1");
        sockets.closeHttpSession("session-1");
        org.assertj.core.api.Assertions.assertThat(connections.closeCause(socket))
                .isEqualTo(RealtimeConnections.CloseCause.SUBJECT_REMOVED);
        verify(socket, times(1)).close(RealtimeConnections.UNAUTHENTICATED);
    }
}
