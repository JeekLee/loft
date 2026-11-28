package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.ListFloors;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.PresenceLeftReason;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldOutbound;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * KI-009: a client that stops reading on a <b>real TCP socket</b> does not hold up the actor or anyone else on its floor,
 * and ends by the M2 overflow policy (close 4500, then the presence leaves after the grace).
 *
 * <p>The stalled client is a raw {@link Socket} with a tiny receive buffer that does the WebSocket handshake itself,
 * joins, and then never reads again. To fill the kernel buffers within the test it keeps sending throttled queries
 * ({@code ListFloors} over 2/s), each answered with a direct {@code WLD-004} that {@link WorldOutbound} never drops.
 * Once the TCP window is full, the socket's {@code world-out} writer blocks inside the container, and the queue
 * depth grows: that growth is the proof that the stall is real (a reading client drains it at once). Small
 * resync/close depths keep the test short; the rest is the production wiring.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.world.capacity=3",
            "loft.world.grace=1s",
            "loft.world.resync-depth=20",
            "loft.world.close-depth=120"
        })
@Import(StalledSocketIT.SmallSendBuffers.class)
class StalledSocketIT {

    private static final Logger log = LoggerFactory.getLogger(StalledSocketIT.class);

    /**
     * The server's socket send buffer, pinned small (Tomcat {@code socket.txBufSize} = SO_SNDBUF, which also turns off
     * Linux's send-buffer autotuning, up to 4 MB on loopback). With the client's small receive window this bounds what
     * the kernel holds for a client that stops reading to a few KB, so the stall shows within seconds.
     */
    @TestConfiguration
    static class SmallSendBuffers {
        @Bean
        WebServerFactoryCustomizer<TomcatServletWebServerFactory> smallSendBuffers() {
            return factory ->
                    factory.addConnectorCustomizers(connector -> connector.setProperty("socket.txBufSize", "4096"));
        }
    }

    private static final int CLOSE_DEPTH = 120;
    private static final int RESYNC_DEPTH = 20;
    /** How late a healthy client's PositionsBatch may be while the other socket is stalled. */
    private static final Duration HEALTHY_BOUND = Duration.ofSeconds(1);

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    @org.springframework.beans.factory.annotation.Autowired
    WorldOutbound worldOutbound;

    /** A spy only to see which close the server chose; every call goes to the real bean. */
    @MockitoSpyBean
    RealtimeConnections connections;

    private final List<Client> clients = new ArrayList<>();
    private final List<String> joined = new ArrayList<>();
    private @Nullable RawClient raw;

    @AfterEach
    void tearDown() throws Exception {
        if (raw != null) {
            raw.close();
        }
        for (Client client : clients) {
            if (client.session.isOpen()) {
                client.session.close();
            }
        }
        joined.forEach(id -> world.tell(new WorldCommand.Leave(new ParticipantId(id))));
        await().atMost(Duration.ofSeconds(10)).until(() -> connections.open().isEmpty());
    }

    @Test
    void aStalledTcpClientDoesNotDelayOthersAndIsClosedWith4500() throws Exception {
        LoftHttp http = new LoftHttp(port);
        Client luna = connect(http.devLogin("luna@example.com", "루나"));
        luna.join();
        Client sol = connect(http.devLogin("sol@example.com", "솔라"));
        sol.join();
        String solId = id("sol@example.com");
        String stuckCookie = http.devLogin("stuck@example.com", "멈춤");
        String stuckId = id("stuck@example.com");

        RawClient stuck = RawClient.open(port, stuckCookie);
        raw = stuck;
        stuck.send(ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build());
        ServerMessage snapshot = stuck.readUntil(ServerMessage::hasSnapshot);
        joined.add(snapshot.getSnapshot().getSelfUserId());
        luna.next(m -> m.hasPresenceJoined()
                && m.getPresenceJoined().getPresence().getUserId().equals(stuckId));
        ConnectionId stuckConnection = connectionOf(stuckId);

        // From here on the raw client never reads. It keeps asking for the floor list (2/s allowed, the rest get
        // WLD-004), 40 frames/s: under the inbound budget (60/s), so only the outbound side can end it.
        AtomicBoolean spamming = new AtomicBoolean(true);
        Thread spammer = Thread.ofPlatform().name("stalled-it-spam").daemon().start(() -> {
            ClientMessage query = ClientMessage.newBuilder()
                    .setListFloors(ListFloors.getDefaultInstance())
                    .build();
            while (spamming.get()) {
                try {
                    stuck.send(query);
                    Thread.sleep(25);
                } catch (IOException | InterruptedException e) {
                    return; // the server closed the socket
                }
            }
        });

        // Meanwhile sol walks one tile back and forth (within the movement budget) and luna must see every step
        // within the bound, until the stalled socket is gone.
        int maxDepth = 0;
        long worstMillis = 0;
        int steps = 0;
        int stalledSteps = 0;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        try {
            while (connections.open().stream().anyMatch(s -> s.getId().equals(stuckConnection.value()))) {
                assertThat(System.nanoTime())
                        .as("the stalled socket closed within 60s")
                        .isLessThan(deadline);
                maxDepth = Math.max(maxDepth, worldOutbound.depth(stuckConnection));
                Thread.sleep(300); // one tile per 300 ms stays within the movement budget (R28)
                int x = steps % 2 == 0 ? 208 : 176; // sol spawns at (176,144)
                long sentAt = System.nanoTime();
                sol.send(ClientMessage.newBuilder()
                        .setMove(Move.newBuilder()
                                .setX(x)
                                .setY(144)
                                .setMoving(false)
                                .setInputSeq(++steps))
                        .build());
                luna.next(
                        m -> m.hasPositionsBatch()
                                && m.getPositionsBatch().getPositionsList().stream()
                                        .anyMatch(p -> p.getUserId().equals(solId) && p.getX() == x),
                        HEALTHY_BOUND);
                worstMillis = Math.max(worstMillis, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - sentAt));
                if (worldOutbound.depth(stuckConnection) > RESYNC_DEPTH) {
                    stalledSteps++; // luna got this step while the other socket's writer was stuck
                }
            }
        } finally {
            spamming.set(false);
            spammer.join(TimeUnit.SECONDS.toMillis(5));
        }

        // The stall was real: the writer was stuck in the container while replies queued (a reading client keeps
        // this at ~0), past the resync depth, and luna kept getting every step meanwhile.
        assertThat(maxDepth).as("stalled socket's queue depth").isGreaterThan(RESYNC_DEPTH);
        assertThat(stalledSteps)
                .as("healthy steps seen while the queue was stuck")
                .isGreaterThanOrEqualTo(2);
        log.debug(
                "Max queue depth {} (close at {}), {} healthy steps ({} while stuck), worst {} ms",
                maxDepth,
                CLOSE_DEPTH,
                steps,
                stalledSteps,
                worstMillis);

        // The server ended it by the M2 policy: close 4500 (WorldRealtime's overflow → RealtimeConnections), and with
        // no other close code (e.g. 1008 from the inbound budget). The close frame itself cannot reach a client that
        // does not read (its window is full), so the
        // container gives up on it and drops the connection: the client sees the stream end, not a 4500 frame.
        verify(connections)
                .close(argThat(s -> s.getId().equals(stuckConnection.value())), eq(CloseStatus.SESSION_NOT_RELIABLE));
        verify(connections, never())
                .close(
                        argThat(s -> s.getId().equals(stuckConnection.value())),
                        argThat(status -> !CloseStatus.SESSION_NOT_RELIABLE.equals(status)));
        assertThat(stuck.readsToEnd()).as("the stalled client's stream ends").isTrue();

        // Its presence follows the disconnect rules: it leaves after the grace.
        ServerMessage left = luna.next(
                m -> m.hasPresenceLeft() && m.getPresenceLeft().getUserId().equals(stuckId), Duration.ofSeconds(5));
        assertThat(left.getPresenceLeft().getReason()).isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_DISCONNECTED);
    }

    // --- helpers

    private ConnectionId connectionOf(String userId) {
        return connections.open().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s)))
                .map(s -> new ConnectionId(s.getId()))
                .findFirst()
                .orElseThrow();
    }

    private String id(String email) {
        return users.findByGoogleSubject("dev:" + email).orElseThrow().id().value();
    }

    private Client connect(String cookie) throws Exception {
        Client client = new Client();
        client.session = RealtimeWebSocketITSupport.connect(port, cookie, new WebSocketHttpHeaders(), client);
        clients.add(client);
        return client;
    }

    private final class Client extends BinaryWebSocketHandler {
        private final BlockingQueue<ServerMessage> received = new LinkedBlockingQueue<>();

        @SuppressWarnings("NullAway.Init")
        private WebSocketSession session;

        @Override
        protected void handleBinaryMessage(WebSocketSession s, BinaryMessage message) throws Exception {
            received.add(ServerMessage.parseFrom(message.getPayload()));
        }

        void send(ClientMessage message) throws Exception {
            synchronized (this) {
                session.sendMessage(new BinaryMessage(message.toByteArray()));
            }
        }

        void join() throws Exception {
            send(ClientMessage.newBuilder()
                    .setJoinWorld(JoinWorld.getDefaultInstance())
                    .build());
            joined.add(next(ServerMessage::hasSnapshot, Duration.ofSeconds(5))
                    .getSnapshot()
                    .getSelfUserId());
        }

        ServerMessage next(Predicate<ServerMessage> wanted) throws InterruptedException {
            return next(wanted, Duration.ofSeconds(5));
        }

        /** The next message matching {@code wanted} within {@code within}; others are skipped. */
        ServerMessage next(Predicate<ServerMessage> wanted, Duration within) throws InterruptedException {
            long deadline = System.nanoTime() + within.toNanos();
            while (true) {
                long left = deadline - System.nanoTime();
                ServerMessage message = left > 0 ? received.poll(left, TimeUnit.NANOSECONDS) : null;
                assertThat(message)
                        .as("a matching server message within %s", within)
                        .isNotNull();
                if (wanted.test(message)) {
                    return message;
                }
            }
        }
    }

    /**
     * A WebSocket client on a raw TCP socket (RFC 6455, just enough for this test), so the test controls when it reads
     * and how much the kernel buffers for it.
     */
    private static final class RawClient implements AutoCloseable {
        /** Linux doubles it and clamps it to its minimum: a few KB of window. */
        private static final int RECEIVE_BUFFER = 1024;

        private final Socket socket;
        private final DataInputStream in;
        private final OutputStream out;

        private RawClient(Socket socket) throws IOException {
            this.socket = socket;
            this.in = new DataInputStream(socket.getInputStream());
            this.out = socket.getOutputStream();
        }

        static RawClient open(int port, String cookie) throws IOException {
            Socket socket = new Socket();
            socket.setReceiveBufferSize(RECEIVE_BUFFER); // before connect, so the window is small from the SYN
            socket.connect(new InetSocketAddress("localhost", port), 5_000);
            socket.setSoTimeout(10_000);
            RawClient client = new RawClient(socket);
            byte[] nonce = new byte[16];
            ThreadLocalRandom.current().nextBytes(nonce);
            String request = "GET /ws HTTP/1.1\r\n"
                    + "Host: localhost:" + port + "\r\n"
                    + "Upgrade: websocket\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + Base64.getEncoder().encodeToString(nonce) + "\r\n"
                    + "Sec-WebSocket-Version: 13\r\n"
                    + "Cookie: " + cookie + "\r\n\r\n";
            client.out.write(request.getBytes(StandardCharsets.US_ASCII));
            client.out.flush();
            String status = client.readLine();
            assertThat(status).as("handshake status").startsWith("HTTP/1.1 101");
            while (!client.readLine().isEmpty()) {
                // headers
            }
            return client;
        }

        private String readLine() throws IOException {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            while (true) {
                int b = in.read();
                if (b < 0) {
                    throw new EOFException();
                }
                if (b == '\n') {
                    break;
                }
                if (b != '\r') {
                    line.write(b);
                }
            }
            return line.toString(StandardCharsets.US_ASCII);
        }

        /** One masked binary frame (clients must mask). */
        synchronized void send(ClientMessage message) throws IOException {
            byte[] payload = message.toByteArray();
            ByteArrayOutputStream frame = new ByteArrayOutputStream();
            frame.write(0x82);
            if (payload.length < 126) {
                frame.write(0x80 | payload.length);
            } else {
                frame.write(0x80 | 126);
                frame.write(payload.length >>> 8);
                frame.write(payload.length & 0xff);
            }
            byte[] mask = new byte[4];
            ThreadLocalRandom.current().nextBytes(mask);
            frame.write(mask);
            for (int i = 0; i < payload.length; i++) {
                frame.write(payload[i] ^ mask[i % 4]);
            }
            out.write(frame.toByteArray());
            out.flush();
        }

        private static final class Frame {
            final int opcode;
            final byte[] payload;

            Frame(int opcode, byte[] payload) {
                this.opcode = opcode;
                this.payload = payload;
            }
        }

        private Frame readFrame() throws IOException {
            int first = in.readUnsignedByte();
            int second = in.readUnsignedByte();
            long length = second & 0x7f;
            if (length == 126) {
                length = in.readUnsignedShort();
            } else if (length == 127) {
                length = in.readLong();
            }
            byte[] payload = new byte[Math.toIntExact(length)];
            in.readFully(payload);
            return new Frame(first & 0x0f, payload);
        }

        ServerMessage readUntil(Predicate<ServerMessage> wanted) throws IOException {
            while (true) {
                Frame frame = readFrame();
                if (frame.opcode == 0x2) {
                    ServerMessage message = ServerMessage.parseFrom(frame.payload);
                    if (wanted.test(message)) {
                        return message;
                    }
                }
            }
        }

        /**
         * Reads what was buffered until the connection ends (EOF or reset); false if a non-data frame came first or it
         * stayed open.
         */
        boolean readsToEnd() {
            try {
                while (readFrame().opcode == 0x2) {
                    // the buffered backlog
                }
                return false;
            } catch (SocketTimeoutException e) {
                return false; // still open
            } catch (IOException e) {
                return true;
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
