package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.api.event.AccountDeletedListener;
import com.jeeklee.loft.identity.api.session.RealtimeLoginRevocation;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.session.MapSession;
import org.springframework.session.MapSessionRepository;
import org.springframework.web.socket.WebSocketSession;

/**
 * Review U5 I1: the handshake check and the registration are separate steps, so a delete or logout that runs
 * between them must still end the socket. The handler registers first and then re-checks.
 */
class RealtimeAdmissionTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final MapSessionRepository httpSessions = new MapSessionRepository(new HashMap<>());
    private final RealtimeConnections connections = RealtimeTestConnections.inline();
    private final RealtimeLoginRevocation revocation =
            new RealtimeLoginRevocation(TestRealtimeBeans.socketLogins(connections));

    @Test
    void validLoginIsRegisteredAndStaysOpen() throws Exception {
        User user = onboarded();
        WebSocketSession socket = socket(user, liveHttpSession());

        handler(users).afterConnectionEstablished(socket);

        verify(socket, never()).close(any());
        assertThat(connections.count(user.id().value())).isEqualTo(1);
    }

    /** Delete committed after the handshake check, before the registration: the revocation saw no socket. */
    @Test
    void accountDeletedBeforeRegistrationIsClosed() throws Exception {
        User user = onboarded();
        WebSocketSession socket = socket(user, liveHttpSession());
        users.delete(user.id());
        new AccountDeletedListener(TestRealtimeBeans.socketLogins(connections))
                .onAccountDeleted(
                        new AccountDeletedListener.AccountDeleted(user.id().value()), null);

        handler(users).afterConnectionEstablished(socket);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /** Logout ran after the handshake check, before the registration. */
    @Test
    void httpSessionGoneBeforeRegistrationIsClosed() throws Exception {
        User user = onboarded();
        String httpSession = liveHttpSession();
        WebSocketSession socket = socket(user, httpSession);
        revocation.onLogout(httpSession);
        httpSessions.deleteById(httpSession);

        handler(users).afterConnectionEstablished(socket);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /**
     * Review U5 r1: a handshake on the same cookie registers and passes its re-check while the logout is still
     * running (session row present). The logout notifies only after deleting the row, so it finds the registered
     * socket and closes it.
     */
    @Test
    void handshakeRacingALogoutIsClosedByTheLogoutThatFollows() throws Exception {
        User user = onboarded();
        String httpSession = liveHttpSession();
        WebSocketSession socket = socket(user, httpSession);

        handler(users).afterConnectionEstablished(socket);
        verify(socket, never()).close(any());
        httpSessions.deleteById(httpSession);
        revocation.onLogout(httpSession);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /** Logout notified twice (e.g. a delete that also runs the logout): harmless. */
    @Test
    void repeatedLogoutNotificationIsHarmless() throws Exception {
        User user = onboarded();
        String httpSession = liveHttpSession();
        WebSocketSession socket = socket(user, httpSession);
        handler(users).afterConnectionEstablished(socket);
        httpSessions.deleteById(httpSession);

        revocation.onLogout(httpSession);
        revocation.onLogout(httpSession);
        new AccountDeletedListener(TestRealtimeBeans.socketLogins(connections))
                .onAccountDeleted(
                        new AccountDeletedListener.AccountDeleted(user.id().value()), null);

        verify(socket, org.mockito.Mockito.atLeastOnce()).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /**
     * Delete commits while the re-check is reading the account (the re-check still sees it): the revocation must
     * find the socket already registered.
     */
    @Test
    void accountDeletedDuringTheReCheckIsClosedByTheRevocation() throws Exception {
        User user = onboarded();
        WebSocketSession socket = socket(user, liveHttpSession());
        UserRepository racing = mock(UserRepository.class);
        when(racing.findById(user.id())).thenAnswer(invocation -> {
            new AccountDeletedListener(TestRealtimeBeans.socketLogins(connections))
                    .onAccountDeleted(
                            new AccountDeletedListener.AccountDeleted(user.id().value()), null);
            return Optional.of(user);
        });

        handler(racing).afterConnectionEstablished(socket);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    @Test
    void userWithoutNicknameIsClosed() throws Exception {
        User user = IdentityFixtures.googleLogins(users).login(new GoogleAccount("sub-2", "b@example.com", true), null);
        WebSocketSession socket = socket(user, liveHttpSession());

        handler(users).afterConnectionEstablished(socket);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    private RealtimeWebSocketHandler handler(UserRepository userRepository) {
        return TestRealtimeBeans.handler(
                IdentityFixtures.CLOCK,
                connections,
                new RealtimeLoginCheck(
                        new com.jeeklee.loft.identity.api.security.IdentityAccountSecurityPolicy(
                                new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                                        new com.jeeklee.loft.identity.application.service.AccountService(
                                                userRepository, event -> {}, fact -> {}, IdentityFixtures.CLOCK)),
                                new org.springframework.web.servlet.handler.HandlerMappingIntrospector()),
                        httpSessions,
                        IdentityFixtures.CLOCK),
                mock(WorldGateway.class));
    }

    private User onboarded() {
        User user = IdentityFixtures.googleLogins(users).login(new GoogleAccount("sub-1", "a@example.com", true), null);
        IdentityFixtures.nicknames(users).set(user.id(), "루나");
        IdentityFixtures.avatars(users).set(user.id(), IdentityFixtures.OTHER_LOOK);
        return users.findById(user.id()).orElseThrow();
    }

    private String liveHttpSession() {
        MapSession session = new MapSession();
        httpSessions.save(session);
        return session.getId();
    }

    private static WebSocketSession socket(User user, String httpSessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        attributes.put(RealtimeSessionAttributes.USER_ID, user.id().value());
        attributes.put(RealtimeSessionAttributes.HTTP_SESSION_ID, httpSessionId);
        when(session.getId()).thenReturn("socket-1");
        when(session.getAttributes()).thenReturn(attributes);
        when(session.isOpen()).thenReturn(true);
        return session;
    }
}
