package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.api.auth.LoginLogoutListener;
import com.jeeklee.loft.identity.application.port.RefreshFamilies;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.Ping;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionSweep;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;
import org.springframework.web.socket.handler.WebSocketSessionDecorator;

/**
 * M1 U5: {@code /ws} needs an onboarded session at the handshake, and a socket dies with its session (logout) or
 * its account (deletion) with close code 4401. Every test logs in again: the cleaner truncates the session tables.
 */
@IntegrationTest
@ActiveProfiles("e2e")
// The recording logout listener lives here rather than in its own IT class, to avoid one more cached context
// (each holds its own connection pool against the shared PostgreSQL container).
@Import(RealtimeAuthIT.RecordingLogoutListenerConfig.class)
@org.springframework.test.context.TestPropertySource(properties = "loft.events.dispatcher-enabled=true")
class RealtimeAuthIT {

    /** What a {@link LoginLogoutListener} saw: the session id and whether that session still existed. */
    record LogoutCall(String sessionId, boolean sessionExisted) {}

    static final List<LogoutCall> LOGOUT_CALLS = new CopyOnWriteArrayList<>();

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingLogoutListenerConfig {
        @Bean
        LoginLogoutListener recordingLogoutListener(RefreshFamilies sessions) {
            return id -> LOGOUT_CALLS.add(new LogoutCall(id, sessions.find(id).isPresent()));
        }
    }

    @Autowired
    RefreshFamilies sessions;

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    AccountService accounts;

    @Autowired
    RealtimeConnections connections;

    @Autowired
    RealtimeSessionSweep sweep;

    private final List<Client> clients = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (Client client : clients) {
            if (client.session.isOpen()) {
                client.session.close();
            }
        }
    }

    @Test
    void anonymousHandshakeIs401() {
        assertThatThrownBy(() -> connect("LOFT_SESSION=none"))
                .isInstanceOf(ExecutionException.class)
                .hasStackTraceContaining("[401]");
    }

    @Test
    void userWithoutNicknameIs403() {
        String session = http().devLogin("new@example.com", null);

        assertThatThrownBy(() -> connect(session))
                .isInstanceOf(ExecutionException.class)
                .hasStackTraceContaining("[403]");
    }

    /**
     * M2 W4 gate: a nickname alone is not onboarded. {@code /ws} stays 403 IDN-004 while {@code GET /api/me} works and
     * names the missing step; after {@code PUT /api/me/avatar} (ids of the real, build-copied manifest) the same
     * session upgrades (101) and gets a pong.
     */
    @Test
    void nicknameOnlyUserIs403UntilTheAvatarStepThenConnects() throws Exception {
        String session = http().devLogin("luna@example.com", "루나", false);

        assertThatThrownBy(() -> connect(session))
                .isInstanceOf(ExecutionException.class)
                .hasStackTraceContaining("[403]");
        var me = http().get("/api/me", session);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).contains("\"onboarding\":\"AVATAR\"").contains("\"avatar\":null");

        var avatar = http().send(
                        "PUT",
                        "/api/me/avatar",
                        session,
                        "{\"skin\":\"tone-4\",\"hairStyle\":\"ponytail\",\"hairColor\":\"mint\","
                                + "\"outfit\":\"hoodie\",\"accessory\":\"cap\"}",
                        true);
        assertThat(avatar.statusCode()).as(avatar.body()).isEqualTo(200);
        assertThat(avatar.body()).contains("\"onboarding\":\"COMPLETE\"");

        Client client = connect(LoftHttp.authCookies(avatar));
        client.ping(7);
        assertThat(client.nextMessage().getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
    }

    @Test
    void onboardedUserGetsPongAndIsRegisteredByUserId() throws Exception {
        String session = http().devLogin("luna@example.com", "루나");

        Client client = connect(session);
        client.ping(99);

        ServerMessage reply = client.nextMessage();
        assertThat(reply.getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        assertThat(reply.getPong().getClientSentAtMs()).isEqualTo(99L);
        assertThat(connections.count(userId("luna@example.com").value())).isEqualTo(1);
    }

    @Test
    void copiedAccessRemainsUsableAfterLogoutButRefreshIsRevoked() throws Exception {
        String session = http().devLogin("luna@example.com", "루나");
        connect(session).session.close();

        assertThat(http().send("POST", "/api/logout", session, null, true).statusCode())
                .isEqualTo(204);

        var copied = connect(session);
        copied.ping(42);
        assertThat(copied.nextMessage().hasPong()).isTrue();
        assertThat(http().send("POST", "/api/auth/refresh", session, null, true).statusCode())
                .isEqualTo(401);
    }

    @Test
    void logoutClosesTheSocketsOfThatSessionOnly() throws Exception {
        String loggingOut = http().devLogin("luna@example.com", "루나");
        String otherDevice = http().devLogin("luna@example.com", null);
        Client tab = connect(loggingOut);
        Client elsewhere = connect(otherDevice);

        assertThat(http().send("POST", "/api/logout", loggingOut, null, true).statusCode())
                .isEqualTo(204);

        assertThat(tab.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
        elsewhere.ping(1);
        assertThat(elsewhere.nextMessage().getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        assertThat(elsewhere.session.isOpen()).isTrue();
    }

    @Test
    void deletingTheAccountClosesEverySocketOfThatUser() throws Exception {
        String session = http().devLogin("luna@example.com", "루나");
        String secondSession = http().devLogin("luna@example.com", null);
        String someoneElse = http().devLogin("sol@example.com", "솔라");
        Client tab1 = connect(session);
        Client tab2 = connect(session);
        Client tab3 = connect(secondSession);
        Client bystander = connect(someoneElse);

        accounts.delete(userId("luna@example.com"));

        assertThat(tab1.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
        assertThat(tab2.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
        assertThat(tab3.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
        bystander.ping(2);
        assertThat(bystander.nextMessage().getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        var copied = connect(session);
        copied.ping(42);
        assertThat(copied.nextMessage().hasPong()).isTrue();
        assertThat(http().send("POST", "/api/auth/refresh", session, null, true).statusCode())
                .isEqualTo(401);
    }

    /**
     * Review U5 r1: logout listeners (the socket close among them) run after the session row is deleted, so a
     * handshake on the same cookie cannot pass its "session still exists" re-check after the close.
     */
    @Test
    void logoutListenersRunAfterTheSessionIsDeleted() {
        LOGOUT_CALLS.clear();
        String cookie = http().devLogin("luna@example.com", "루나");
        String sessionId = sessionId(cookie);
        assertThat(sessions.find(sessionId).orElse(null))
                .as("session exists before logout")
                .isNotNull();

        assertThat(http().send("POST", "/api/logout", cookie, null, true).statusCode())
                .isEqualTo(204);

        assertThat(LOGOUT_CALLS).containsExactly(new LogoutCall(sessionId, false));
    }

    /** Deletion commits independently of remaining Redis family keys; refresh cannot resurrect the account. */
    @Test
    void deleteMeRejectsRefreshAndClearsBrowserCookies() {
        String cookie = http().devLogin("sol@example.com", "솔라");
        var deleted = http().send("DELETE", "/api/me", cookie, null, true);
        assertThat(deleted.statusCode()).isEqualTo(204);
        assertThat(LoftHttp.setCookie(deleted, "LOFT_ACCESS"))
                .hasValueSatisfying(header -> assertThat(header).contains("Max-Age=0"));
        assertThat(http().send("POST", "/api/auth/refresh", cookie, null, true).statusCode())
                .isEqualTo(401);
    }

    @Test
    void sweepEnforcesVerifiedExpiryWithoutRedisFamilyLookup() throws Exception {
        String expiring = http().devLogin("luna@example.com", "루나");
        String live = http().devLogin("sol@example.com", "솔라");
        Client tab = connect(expiring);
        Client other = connect(live);
        for (var server : connections.open()) {
            if (userId("luna@example.com").value().equals(RealtimeSessionAttributes.userId(server)))
                server.getAttributes()
                        .put(
                                RealtimeSessionAttributes.EXPIRES_AT,
                                java.time.Instant.now().minusSeconds(1));
        }
        sweep.sweep();
        assertThat(tab.nextClose()).isEqualTo(com.jeeklee.loft.shared.support.realtime.AuthSocketExpiry.AUTH_EXPIRED);
        other.ping(3);
        assertThat(other.nextMessage().hasPong()).isTrue();
    }

    @Autowired
    com.jeeklee.loft.shared.support.security.properties.JwtProperties jwtProperties;

    @Test
    void accessExpiryTimerCloses4410WithoutWaitingForTheSweep() throws Exception {
        String cookies = http().devLogin("timer@example.com", "타이머");
        String family = sessionId(cookies);
        var issuer = new com.jeeklee.loft.identity.api.auth.JwtProvider(
                jwtProperties, java.time.Clock.offset(java.time.Clock.systemUTC(), java.time.Duration.ofSeconds(-898)));
        var token = issuer.access(
                new com.jeeklee.loft.identity.application.dto.AuthAccount(
                        userId("timer@example.com").value(), "USER", 0, true),
                family);
        String shortCookie = "LOFT_ACCESS=" + token.value();
        var tab = connect(shortCookie);
        assertThat(tab.nextClose()).isEqualTo(com.jeeklee.loft.shared.support.realtime.AuthSocketExpiry.AUTH_EXPIRED);
        assertThat(http().send("POST", "/api/auth/refresh", cookies, null, true).statusCode())
                .isEqualTo(204);
    }

    /** R19: on the real container, every write on the socket is capped at the send time limit (default 5s). */
    @Test
    void containerBlockingSendTimeoutIsTheSendTimeLimit() throws Exception {
        connect(http().devLogin("luna@example.com", "루나"));

        UserId luna = userId("luna@example.com");
        WebSocketSession server = WebSocketSessionDecorator.unwrap(connections.open().stream()
                .filter(socket -> luna.value().equals(RealtimeSessionAttributes.userId(socket)))
                .findFirst()
                .orElseThrow());
        jakarta.websocket.Session container =
                ((NativeWebSocketSession) server).getNativeSession(jakarta.websocket.Session.class);
        assertThat(container).isNotNull();
        assertThat(container.getUserProperties())
                .containsEntry(RealtimeConnections.TOMCAT_BLOCKING_SEND_TIMEOUT, 5_000L);
    }

    /** m5: Pongs being written while the logout closes the socket (another thread) still end in a clean 4401. */
    @Test
    void pingsRacingALogoutEndWithTheUnauthenticatedClose() throws Exception {
        String session = http().devLogin("luna@example.com", "루나");
        Client tab = connect(session);
        for (int i = 0; i < 50; i++) {
            tab.ping(i);
        }

        assertThat(http().send("POST", "/api/logout", session, null, true).statusCode())
                .isEqualTo(204);

        assertThat(tab.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
    }

    private static String sessionId(String cookies) {
        return java.util.Arrays.stream(cookies.split(";\\s*"))
                .filter(pair -> pair.startsWith("LOFT_REFRESH="))
                .map(pair -> pair.substring("LOFT_REFRESH=".length()).split("\\.")[0])
                .findFirst()
                .orElseThrow();
    }

    private LoftHttp http() {
        return new LoftHttp(port);
    }

    private UserId userId(String email) {
        return users.findByGoogleSubject("dev:" + email).orElseThrow().id();
    }

    private Client connect(String sessionCookie) throws Exception {
        Client client = new Client();
        client.session = RealtimeWebSocketITSupport.connect(port, sessionCookie, new WebSocketHttpHeaders(), client);
        clients.add(client);
        return client;
    }

    private static final class Client extends BinaryWebSocketHandler {
        private final BlockingQueue<ServerMessage> received = new LinkedBlockingQueue<>();
        private final BlockingQueue<CloseStatus> closed = new LinkedBlockingQueue<>();

        @SuppressWarnings("NullAway.Init")
        private WebSocketSession session;

        @Override
        protected void handleBinaryMessage(WebSocketSession s, BinaryMessage message) throws Exception {
            received.add(ServerMessage.parseFrom(message.getPayload()));
        }

        @Override
        public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
            closed.add(status);
        }

        void ping(long clientSentAtMs) throws Exception {
            session.sendMessage(new BinaryMessage(ClientMessage.newBuilder()
                    .setPing(Ping.newBuilder().setClientSentAtMs(clientSentAtMs))
                    .build()
                    .toByteArray()));
        }

        ServerMessage nextMessage() throws InterruptedException {
            ServerMessage message = received.poll(5, TimeUnit.SECONDS);
            assertThat(message).as("server reply within 5s").isNotNull();
            return message;
        }

        CloseStatus nextClose() throws InterruptedException {
            CloseStatus status = closed.poll(5, TimeUnit.SECONDS);
            assertThat(status).as("server close within 5s").isNotNull();
            return status;
        }
    }
}
