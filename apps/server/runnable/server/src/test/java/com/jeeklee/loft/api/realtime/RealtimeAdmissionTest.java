package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.support.realtime.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

/** Revocation between handshake BEGIN and registration is fenced, including already registered sockets. */
class RealtimeAdmissionTest {
    private final RealtimeConnections connections = RealtimeTestConnections.inline();
    private final Clock clock = Clock.fixed(Instant.parse("2026-03-01T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void validLoginIsRegisteredAndStaysOpen() throws Exception {
        var socket = socket("user", "family");
        assertThat(connections.registerAuthenticated(socket, clock)).isTrue();
        verify(socket, never()).close(any());
        assertThat(connections.count("user")).isOne();
        connections.remove(socket);
    }

    @Test
    void deletionBetweenBeginAndRegistrationClosesSocket() throws Exception {
        var socket = socket("user", "family");
        connections.closeUser("user", RealtimeConnections.CloseCause.SUBJECT_REMOVED);
        assertThat(connections.registerAuthenticated(socket, clock)).isFalse();
        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
        assertThat(connections.count("user")).isZero();
    }

    @Test
    void logoutBetweenBeginAndRegistrationClosesSocket() throws Exception {
        var socket = socket("user", "family");
        connections.closeFamily("family");
        assertThat(connections.registerAuthenticated(socket, clock)).isFalse();
        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    @Test
    void logoutClosesOnlyItsFamilyAndRepeatedNotificationIsHarmless() throws Exception {
        var first = socket("user", "first");
        var other = socket("user", "other");
        assertThat(connections.registerAuthenticated(first, clock)).isTrue();
        assertThat(connections.registerAuthenticated(other, clock)).isTrue();
        connections.closeFamily("first");
        connections.closeFamily("first");
        verify(first, atLeastOnce()).close(RealtimeConnections.UNAUTHENTICATED);
        verify(other, never()).close(any());
        connections.remove(first);
        connections.remove(other);
    }

    @Test
    void deletionClosesAllFamiliesAndRetainsRemovalCause() {
        var first = socket("user", "first");
        var other = socket("user", "other");
        connections.registerAuthenticated(first, clock);
        connections.registerAuthenticated(other, clock);
        connections.closeUser("user", RealtimeConnections.CloseCause.SUBJECT_REMOVED);
        connections.closeFamily("first");
        assertThat(connections.closeCause(first)).isEqualTo(RealtimeConnections.CloseCause.SUBJECT_REMOVED);
        assertThat(connections.closeCause(other)).isEqualTo(RealtimeConnections.CloseCause.SUBJECT_REMOVED);
        connections.remove(first);
        connections.remove(other);
    }

    @Test
    void missingVerifiedMetadataIsRejected() throws Exception {
        var socket = socket("user", "family");
        socket.getAttributes().remove(RealtimeSessionAttributes.EXPIRES_AT);
        assertThat(connections.registerAuthenticated(socket, clock)).isFalse();
        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    private WebSocketSession socket(String user, String family) {
        var socket = mock(WebSocketSession.class);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put(RealtimeConnections.AUTH_TICKET, connections.beginHandshake());
        attrs.put(RealtimeSessionAttributes.USER_ID, user);
        attrs.put(RealtimeSessionAttributes.FAMILY_ID, family);
        attrs.put(RealtimeSessionAttributes.AUTH_VERSION, 0L);
        attrs.put(RealtimeSessionAttributes.EXPIRES_AT, clock.instant().plusSeconds(900));
        when(socket.getId()).thenReturn(family);
        when(socket.getAttributes()).thenReturn(attrs);
        when(socket.isOpen()).thenReturn(true);
        return socket;
    }
}
