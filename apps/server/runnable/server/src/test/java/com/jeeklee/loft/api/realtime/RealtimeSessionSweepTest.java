package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionSweep;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.session.MapSession;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.web.socket.WebSocketSession;

/**
 * KI-006 / M1 review m7: the periodic sweep closes sockets whose HTTP session expired or whose account is gone, by
 * the injected clock; called directly, no sleeping.
 */
class RealtimeSessionSweepTest {

    private static final Instant LAST_SEEN = Instant.parse("2026-03-01T00:00:00Z");
    private static final Duration TIMEOUT = Duration.ofDays(30);

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final Map<String, Session> sessionRows = new HashMap<>();
    private final RealtimeConnections connections = RealtimeTestConnections.inline();
    // One service for the whole test: each new one restarts the seeded id generator (same UserId again).
    private final GoogleLoginService logins = IdentityFixtures.googleLogins(users);

    @Test
    void keepsASocketWhoseLoginIsAlive() throws Exception {
        WebSocketSession socket = register(onboarded("sub-1", "루나"), httpSession("http-a"));

        int closed = sweepAt(LAST_SEEN.plus(TIMEOUT).minusSeconds(1));

        assertThat(closed).isZero();
        verify(socket, never()).close(any());
    }

    @Test
    void closesASocketWhoseHttpSessionExpiredByTheClock() throws Exception {
        WebSocketSession socket = register(onboarded("sub-1", "루나"), httpSession("http-a"));
        WebSocketSession other = register(onboarded("sub-2", "솔라"), httpSession("http-b"));
        sessionRows.get("http-b").setLastAccessedTime(LAST_SEEN.plus(TIMEOUT));

        int closed = sweepAt(LAST_SEEN.plus(TIMEOUT));

        assertThat(closed).isEqualTo(1);
        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
        verify(other, never()).close(any());
    }

    @Test
    void closesASocketWhoseHttpSessionRowIsGone() throws Exception {
        WebSocketSession socket = register(onboarded("sub-1", "루나"), httpSession("http-a"));
        sessionRows.remove("http-a");

        sweepAt(LAST_SEEN);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    @Test
    void closesASocketWhoseAccountIsGone() throws Exception {
        User user = onboarded("sub-1", "루나");
        WebSocketSession socket = register(user, httpSession("http-a"));
        users.delete(user.id());

        sweepAt(LAST_SEEN);

        verify(socket).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /** Only a positive "gone" closes: a lookup that fails (database down) leaves every socket open. */
    @Test
    void aFailingLookupClosesNothingAndTheSweepGoesOn() throws Exception {
        User first = onboarded("sub-1", "루나");
        WebSocketSession unlucky = register(first, httpSession("http-a"));
        User second = onboarded("sub-2", "솔라");
        WebSocketSession expired = register(second, httpSession("http-b"));
        sessionRows.remove("http-b");
        UserRepository failing = mock(UserRepository.class);
        when(failing.findById(first.id())).thenThrow(new IllegalStateException("database down"));
        when(failing.findById(second.id())).thenReturn(users.findById(second.id()));

        new RealtimeSessionSweep(connections, check(failing, LAST_SEEN), RealtimeProperties.defaults()).sweep();

        verify(unlucky, never()).close(any());
        verify(expired).close(RealtimeConnections.UNAUTHENTICATED);
    }

    @Test
    void startsAndStopsItsSchedule() {
        RealtimeSessionSweep sweep =
                new RealtimeSessionSweep(connections, check(users, LAST_SEEN), RealtimeProperties.defaults());

        sweep.start();
        assertThat(sweep.isRunning()).isTrue();
        sweep.stop();
        assertThat(sweep.isRunning()).isFalse();
    }

    private int sweepAt(Instant now) {
        return new RealtimeSessionSweep(connections, check(users, now), RealtimeProperties.defaults()).sweep();
    }

    private RealtimeLoginCheck check(UserRepository userRepository, Instant now) {
        return new RealtimeLoginCheck(
                new com.jeeklee.loft.identity.api.security.IdentityAccountSecurityPolicy(
                        new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                                new com.jeeklee.loft.identity.application.service.AccountService(
                                        userRepository, event -> {}, fact -> {}, IdentityFixtures.CLOCK)),
                        new org.springframework.web.servlet.handler.HandlerMappingIntrospector()),
                sessions(),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    /** Rows as stored, without the wall-clock expiry of MapSessionRepository: the check's clock decides. */
    private SessionRepository<Session> sessions() {
        return new SessionRepository<>() {
            @Override
            public Session createSession() {
                throw new UnsupportedOperationException();
            }

            @Override
            public void save(Session session) {
                sessionRows.put(session.getId(), session);
            }

            @Override
            public Session findById(String id) {
                return sessionRows.get(id);
            }

            @Override
            public void deleteById(String id) {
                sessionRows.remove(id);
            }
        };
    }

    private String httpSession(String id) {
        MapSession session = new MapSession(id);
        session.setMaxInactiveInterval(TIMEOUT);
        session.setLastAccessedTime(LAST_SEEN);
        sessionRows.put(id, session);
        return id;
    }

    private User onboarded(String subject, String name) {
        User user = logins.login(new GoogleAccount(subject, subject + "@example.com", true), null);
        IdentityFixtures.nicknames(users).set(user.id(), name);
        IdentityFixtures.avatars(users).set(user.id(), IdentityFixtures.OTHER_LOOK);
        return users.findById(user.id()).orElseThrow();
    }

    private WebSocketSession register(User user, String httpSessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        attributes.put(RealtimeSessionAttributes.USER_ID, user.id().value());
        attributes.put(RealtimeSessionAttributes.HTTP_SESSION_ID, httpSessionId);
        when(session.getId()).thenReturn("socket-" + httpSessionId);
        when(session.getAttributes()).thenReturn(attributes);
        when(session.isOpen()).thenReturn(true);
        connections.register(session);
        return session;
    }
}
