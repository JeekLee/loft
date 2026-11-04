package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/** A {@code /ws} client for integration tests: records every server message in order and can wait for one. */
public final class WorldSocketTestClient extends BinaryWebSocketHandler {

    private final BlockingQueue<ServerMessage> pending = new LinkedBlockingQueue<>();
    /** Everything received, in order (never consumed by {@link #next}). */
    private final List<ServerMessage> all = new CopyOnWriteArrayList<>();

    @SuppressWarnings("NullAway.Init")
    private WebSocketSession session;

    private int inputSeq;

    private WorldSocketTestClient() {}

    /** Opens {@code /ws} with the {@code LOFT_SESSION=<value>} pair of a dev login. */
    public static WorldSocketTestClient connect(int port, String sessionCookie) throws Exception {
        WorldSocketTestClient client = new WorldSocketTestClient();
        client.session = RealtimeWebSocketITSupport.connect(port, sessionCookie, new WebSocketHttpHeaders(), client);
        return client;
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession s, BinaryMessage message) throws Exception {
        ServerMessage parsed = ServerMessage.parseFrom(message.getPayload());
        all.add(parsed);
        pending.add(parsed);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {}

    public void send(ClientMessage message) throws Exception {
        synchronized (this) {
            session.sendMessage(new BinaryMessage(message.toByteArray()));
        }
    }

    /** Joins and returns the Snapshot. */
    public ServerMessage join() throws Exception {
        send(ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build());
        return next(ServerMessage::hasSnapshot);
    }

    /** One tile per Move, 300 ms apart (within the movement budget R28); the last one stops. */
    public void walk(int[][] path) throws Exception {
        for (int i = 0; i < path.length; i++) {
            Thread.sleep(300);
            send(ClientMessage.newBuilder()
                    .setMove(Move.newBuilder()
                            .setX(path[i][0])
                            .setY(path[i][1])
                            .setMoving(i < path.length - 1)
                            .setInputSeq(++inputSeq))
                    .build());
        }
    }

    /** The next message matching {@code wanted} within 5 s; others are skipped. */
    public ServerMessage next(Predicate<ServerMessage> wanted) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (true) {
            long left = deadline - System.nanoTime();
            ServerMessage message = left > 0 ? pending.poll(left, TimeUnit.NANOSECONDS) : null;
            assertThat(message).as("a matching server message within 5s").isNotNull();
            if (wanted.test(message)) {
                return message;
            }
        }
    }

    /** Waits {@code millis}, failing on any message matching {@code unwanted}. */
    public void assertNothing(Predicate<ServerMessage> unwanted, long millis) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        long left;
        while ((left = deadline - System.nanoTime()) > 0) {
            ServerMessage message = pending.poll(left, TimeUnit.NANOSECONDS);
            if (message != null) {
                assertThat(unwanted.test(message))
                        .as("unexpected %s", message.getBodyCase())
                        .isFalse();
            }
        }
    }

    /** Everything received so far, in arrival order. */
    public List<ServerMessage> received() {
        return List.copyOf(all);
    }

    public boolean isOpen() {
        return session.isOpen();
    }

    public void close() throws Exception {
        session.close();
    }
}
