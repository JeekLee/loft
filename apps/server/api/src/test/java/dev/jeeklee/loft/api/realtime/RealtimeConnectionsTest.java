package dev.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.jeeklee.loft.identity.domain.model.UserId;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeConnectionsTest {

    private static final UserId ALICE = new UserId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    private static final UserId BOB = new UserId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c");

    private final RealtimeConnections connections = new RealtimeConnections();

    @Test
    void closesEverySocketOfAUserWithTheUnauthenticatedCode() throws Exception {
        WebSocketSession tab1 = socket("s1", ALICE, "http-a");
        WebSocketSession tab2 = socket("s2", ALICE, "http-b");
        WebSocketSession other = socket("s3", BOB, "http-c");
        connections.add(tab1);
        connections.add(tab2);
        connections.add(other);

        connections.closeUser(ALICE);

        verify(tab1).close(RealtimeConnections.UNAUTHENTICATED);
        verify(tab2).close(RealtimeConnections.UNAUTHENTICATED);
        verify(other, never()).close(any());
    }

    @Test
    void closesOnlyTheSocketsOpenedWithThatHttpSession() throws Exception {
        WebSocketSession sameSession1 = socket("s1", ALICE, "http-a");
        WebSocketSession sameSession2 = socket("s2", ALICE, "http-a");
        WebSocketSession otherSession = socket("s3", ALICE, "http-b");
        connections.add(sameSession1);
        connections.add(sameSession2);
        connections.add(otherSession);

        connections.closeHttpSession("http-a");

        verify(sameSession1).close(RealtimeConnections.UNAUTHENTICATED);
        verify(sameSession2).close(RealtimeConnections.UNAUTHENTICATED);
        verify(otherSession, never()).close(any());
    }

    @Test
    void removedSocketsAreNotClosedAgain() throws Exception {
        WebSocketSession tab = socket("s1", ALICE, "http-a");
        connections.add(tab);

        connections.remove(tab);
        connections.closeUser(ALICE);
        connections.closeHttpSession("http-a");

        verify(tab, never()).close(any());
        assertThat(connections.count(ALICE)).isZero();
    }

    @Test
    void oneFailingCloseDoesNotStopTheOthers() throws Exception {
        WebSocketSession broken = socket("s1", ALICE, "http-a");
        WebSocketSession tab = socket("s2", ALICE, "http-a");
        doThrow(new IOException("gone")).when(broken).close(any(CloseStatus.class));
        connections.add(broken);
        connections.add(tab);

        connections.closeUser(ALICE);

        verify(tab).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /** Review U5 M1: a failed close keeps the socket tracked, so a later revocation reaches it again. */
    @Test
    void socketWhoseCloseFailedStaysTrackedAndIsRetried() throws Exception {
        WebSocketSession broken = socket("s1", ALICE, "http-a");
        doThrow(new IOException("busy")).when(broken).close(any(CloseStatus.class));
        connections.add(broken);

        connections.closeUser(ALICE);

        assertThat(connections.count(ALICE)).isEqualTo(1);
        connections.closeHttpSession("http-a");
        verify(broken, times(2)).close(RealtimeConnections.UNAUTHENTICATED);
    }

    @Test
    void closedSocketLeavesTheRegistryOnlyWhenRemoved() throws Exception {
        WebSocketSession tab = socket("s1", ALICE, "http-a");
        connections.add(tab);

        connections.closeUser(ALICE);
        assertThat(connections.count(ALICE)).isEqualTo(1);

        connections.remove(tab);
        assertThat(connections.count(ALICE)).isZero();
    }

    @Test
    void socketWithoutBoundUserIsIgnored() {
        WebSocketSession unbound = socket("s1", null, null);

        connections.add(unbound);

        assertThat(connections.count(ALICE)).isZero();
    }

    @Test
    void unauthenticatedCloseCodeIs4401() {
        assertThat(RealtimeConnections.UNAUTHENTICATED.getCode()).isEqualTo(4401);
        assertThat(RealtimeConnections.UNAUTHENTICATED.getReason()).isEqualTo("unauthenticated");
    }

    private static WebSocketSession socket(String id, @Nullable UserId user, @Nullable String httpSessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        if (user != null) {
            attributes.put(RealtimeSessionAttributes.USER_ID, user);
        }
        if (httpSessionId != null) {
            attributes.put(RealtimeSessionAttributes.HTTP_SESSION_ID, httpSessionId);
        }
        when(session.getId()).thenReturn(id);
        when(session.getAttributes()).thenReturn(attributes);
        when(session.isOpen()).thenReturn(true);
        return session;
    }
}
