package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeCloseLoggingTest {
    @Test
    void logsCloseFieldsWithoutRawIdentity() {
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.EPOCH, Instant.EPOCH.plusSeconds(73));
        var connections = mock(RealtimeConnections.class);
        var login = mock(RealtimeLoginCheck.class);
        var socket = mock(WebSocketSession.class);
        var attributes = new HashMap<String, Object>();
        String rawId = "01900000-0000-7000-8000-000000000001";
        attributes.put(RealtimeSessionAttributes.USER_ID, new UserId(rawId).value());
        when(socket.getAttributes()).thenReturn(attributes);
        when(connections.register(socket)).thenReturn(socket);
        when(login.isStillValid(socket)).thenReturn(true);
        var handler = TestRealtimeBeans.handler(clock, connections, login, mock(WorldGateway.class));
        var logger = (Logger) LoggerFactory.getLogger(RealtimeWebSocketHandler.class);
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        logger.addAppender(capture);
        try {
            handler.afterConnectionEstablished(socket);
            handler.afterConnectionClosed(socket, new CloseStatus(1000, "x".repeat(80)));
            assertThat(capture.list).hasSize(1);
            var event = capture.list.getFirst();
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage())
                    .contains("code=1000", "reason=" + "x".repeat(64), "ageSeconds=73")
                    .contains("user=18da14df")
                    .doesNotContain(rawId, "x".repeat(65));
        } finally {
            logger.detachAppender(capture);
            capture.stop();
        }
    }

    @Test
    void logsAnonymousSocketAndNullReason() {
        var socket = mock(WebSocketSession.class);
        when(socket.getAttributes()).thenReturn(new HashMap<>());
        var handler = TestRealtimeBeans.handler(
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                mock(RealtimeConnections.class),
                mock(RealtimeLoginCheck.class),
                mock(WorldGateway.class));
        var logger = (Logger) LoggerFactory.getLogger(RealtimeWebSocketHandler.class);
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        logger.addAppender(capture);
        try {
            handler.afterConnectionClosed(socket, new CloseStatus(1006));
            assertThat(capture.list).hasSize(1);
            assertThat(capture.list.getFirst().getFormattedMessage())
                    .contains("code=1006", "reason=", "user=anon", "ageSeconds=0");
        } finally {
            logger.detachAppender(capture);
            capture.stop();
        }
    }
}
