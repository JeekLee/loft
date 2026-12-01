package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.Ping;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.RequestPlayback;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

@IntegrationTest
// /ws needs a logged-in, onboarded session (M1); e2e enables the dev login and otherwise keeps production
// defaults (no extra allowed origins).
@ActiveProfiles("e2e")
// Explicit: @IntegrationTest names its classes, so nested @TestConfiguration is not auto-detected.
@Import(RealtimeWebSocketIT.FixedClockConfig.class)
class RealtimeWebSocketIT {

    // Redis enforces refresh-family absolute expiry using its own real clock.
    private static final Instant FIXED_NOW = Instant.now();

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }
    }

    @LocalServerPort
    int port;

    private final BlockingQueue<ServerMessage> received = new LinkedBlockingQueue<>();
    private final BlockingQueue<CloseStatus> closed = new LinkedBlockingQueue<>();
    private WebSocketSession session;
    private String sessionCookie;

    @BeforeEach
    void connect() throws Exception {
        BinaryWebSocketHandler client = new BinaryWebSocketHandler() {
            @Override
            protected void handleBinaryMessage(WebSocketSession s, BinaryMessage message) throws Exception {
                received.add(ServerMessage.parseFrom(message.getPayload()));
            }

            @Override
            public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
                closed.add(status);
            }
        };
        sessionCookie = new LoftHttp(port).devLogin("ws@example.com", "소켓");
        session = RealtimeWebSocketITSupport.connect(port, sessionCookie, new WebSocketHttpHeaders(), client);
    }

    @AfterEach
    void disconnect() throws Exception {
        if (session != null && session.isOpen()) {
            session.close();
        }
    }

    @Test
    void pingIsAnsweredWithPong() throws Exception {
        sendPing(1234);

        ServerMessage reply = nextMessage();
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        assertThat(reply.getPong().getClientSentAtMs()).isEqualTo(1234L);
        assertThat(reply.getPong().getServerNowMs()).isEqualTo(FIXED_NOW.toEpochMilli());
    }

    @Test
    void garbageBinaryFrameGetsErrorAndConnectionStaysOpen() throws Exception {
        session.sendMessage(new BinaryMessage(ByteBuffer.wrap(new byte[] {0x0a, (byte) 0xff, (byte) 0xff})));

        ServerMessage reply = nextMessage();
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getBodyCase()).isEqualTo(ServerMessage.BodyCase.ERROR);
        assertThat(reply.getError().getCode()).isEqualTo("COM-400");

        sendPing(42);
        ServerMessage pong = nextMessage();
        assertThat(pong.getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        assertThat(pong.getPong().getClientSentAtMs()).isEqualTo(42L);
        assertConnectionOpen();
    }

    @Test
    void textFrameGetsError() throws Exception {
        session.sendMessage(new TextMessage("hello"));

        ServerMessage reply = nextMessage();
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getBodyCase()).isEqualTo(ServerMessage.BodyCase.ERROR);
        assertThat(reply.getError().getCode()).isEqualTo("COM-400");

        sendPing(7);
        assertThat(nextMessage().getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        assertConnectionOpen();
    }

    @Test
    void unjoinedFriendVisitGetsErrorAndTheSocketStillAnswersPing() throws Exception {
        session.sendMessage(new BinaryMessage(ClientMessage.newBuilder()
                .setVisitFriendStudio(com.jeeklee.loft.protocol.v1.VisitFriendStudio.newBuilder()
                        .setFriendUserId("friend")
                        .setPassword("never logged"))
                .build()
                .toByteArray()));
        ServerMessage reply = nextMessage();
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getError().getCode()).isEqualTo("WLD-002");
        sendPing(180);
        assertThat(nextMessage().getPong().getClientSentAtMs()).isEqualTo(180);
        assertConnectionOpen();
    }

    @Test
    void emptyClientMessageGetsError() throws Exception {
        session.sendMessage(new BinaryMessage(ClientMessage.getDefaultInstance().toByteArray()));

        ServerMessage reply = nextMessage();
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getError().getCode()).isEqualTo("COM-400");
        assertConnectionOpen();
    }

    /**
     * M5 Ruling R19: a RequestPlayback the server cannot serve (here: the socket never joined, so it is in no channel;
     * no current channel) gets the direct EMPTY PlaybackState, never an Error (an Error would
     * be read as the answer to another pending request).
     */
    @Test
    void requestPlaybackOutsideEveryChannelGetsTheEmptyPlaybackState() throws Exception {
        session.sendMessage(new BinaryMessage(ClientMessage.newBuilder()
                .setRequestPlayback(RequestPlayback.getDefaultInstance())
                .build()
                .toByteArray()));

        ServerMessage reply = nextMessage();
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getBodyCase()).isEqualTo(ServerMessage.BodyCase.PLAYBACK_STATE);
        assertThat(reply.getPlaybackState()).isEqualTo(PlaybackState.getDefaultInstance());
        assertConnectionOpen();
    }

    @Test
    void anonymousHandshakeIsRejectedBeforeUpgrade() {
        assertThatThrownBy(() -> new StandardWebSocketClient()
                        .execute(new BinaryWebSocketHandler(), "ws://localhost:" + port + "/ws")
                        .get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasStackTraceContaining("[401]");
    }

    @Test
    void defaultConfigRejectsForeignOrigin() {
        // No LOFT_WS_ALLOWED_ORIGINS and no dev profile: not even the Vite dev origin is accepted.
        for (String origin : new String[] {"http://localhost:5173", "https://evil.example"}) {
            assertThatThrownBy(() -> connectWithOrigin(origin))
                    .as("origin %s", origin)
                    .isInstanceOf(ExecutionException.class)
                    .hasStackTraceContaining("[403]");
        }
    }

    /**
     * Final review Minor 5: the origin is refused before the login is looked at, so a deployed stack can be checked
     * without a session (smoke.sh) and a foreign page never costs a session lookup. Same origin without a session is
     * still the login's 401.
     */
    @Test
    void aForeignOriginIsRefusedWith403EvenWithoutASession() {
        WebSocketHttpHeaders foreign = new WebSocketHttpHeaders();
        foreign.setOrigin("https://evil.example");
        assertThatThrownBy(() -> new StandardWebSocketClient()
                        .execute(new BinaryWebSocketHandler(), foreign, URI.create("ws://localhost:" + port + "/ws"))
                        .get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasStackTraceContaining("[403]");

        WebSocketHttpHeaders same = new WebSocketHttpHeaders();
        same.setOrigin("http://localhost:" + port);
        assertThatThrownBy(() -> new StandardWebSocketClient()
                        .execute(new BinaryWebSocketHandler(), same, URI.create("ws://localhost:" + port + "/ws"))
                        .get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasStackTraceContaining("[401]");
    }

    @Test
    void defaultConfigAcceptsSameOrigin() throws Exception {
        WebSocketSession sameOrigin = connectWithOrigin("http://localhost:" + port);
        try {
            assertThat(sameOrigin.isOpen()).isTrue();
        } finally {
            sameOrigin.close();
        }
    }

    private WebSocketSession connectWithOrigin(String origin) throws Exception {
        return RealtimeWebSocketITSupport.connectWithOrigin(port, sessionCookie, origin);
    }

    private void sendPing(long clientSentAtMs) throws Exception {
        ClientMessage ping = ClientMessage.newBuilder()
                .setPing(Ping.newBuilder().setClientSentAtMs(clientSentAtMs))
                .build();
        session.sendMessage(new BinaryMessage(ping.toByteArray()));
    }

    private ServerMessage nextMessage() throws InterruptedException {
        ServerMessage message = received.poll(5, TimeUnit.SECONDS);
        assertThat(message).as("server reply within 5s").isNotNull();
        return message;
    }

    private void assertConnectionOpen() {
        assertThat(closed).as("server must not close the connection").isEmpty();
        assertThat(session.isOpen()).isTrue();
    }
}
