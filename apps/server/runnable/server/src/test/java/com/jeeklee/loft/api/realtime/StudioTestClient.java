package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.EnterStudio;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.LeaveStudio;
import com.jeeklee.loft.protocol.v1.ListFloors;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.Presence;
import com.jeeklee.loft.protocol.v1.SendChat;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.Snapshot;
import com.jeeklee.loft.protocol.v1.UseElevator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * One real socket of the studio ITs (M4 S5): sends client messages, keeps what the server sent in arrival order, and
 * walks one tile per move, 300 ms apart (the movement budget, R28).
 */
final class StudioTestClient extends BinaryWebSocketHandler {

    private final BlockingQueue<ServerMessage> received = new LinkedBlockingQueue<>();

    @SuppressWarnings("NullAway.Init")
    WebSocketSession session;

    /** Self id and feet position, from the last snapshot this client got (join, elevator, studio). */
    @SuppressWarnings("NullAway.Init")
    String selfId;

    int x;
    int y;

    /** The session cookie it connected with (set by the ITs that also call HTTP). */
    @SuppressWarnings("NullAway.Init")
    String cookie;

    private int inputSeq;

    static StudioTestClient connect(int port, String cookie) throws Exception {
        StudioTestClient client = new StudioTestClient();
        client.session = RealtimeWebSocketITSupport.connect(port, cookie, new WebSocketHttpHeaders(), client);
        return client;
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession s, BinaryMessage message) throws Exception {
        received.add(ServerMessage.parseFrom(message.getPayload()));
    }

    void send(ClientMessage message) throws Exception {
        synchronized (this) {
            session.sendMessage(new BinaryMessage(message.toByteArray()));
        }
    }

    /** Joins the world; returns the hall Snapshot. */
    ServerMessage join() throws Exception {
        send(ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build());
        ServerMessage snapshot = next(ServerMessage::hasSnapshot);
        assertThat(snapshot.getScope().getFloorId()).isEqualTo("1");
        place(snapshot.getSnapshot());
        return snapshot;
    }

    /** From a hall spawn (y 144) to the elevator, then up to {@code floor}; returns the FloorChanged. */
    ServerMessage rideTo(String floor) throws Exception {
        walkTo(80, 144);
        walk(80, 112);
        send(ClientMessage.newBuilder()
                .setUseElevator(UseElevator.newBuilder().setFloorId(floor))
                .build());
        ServerMessage changed = next(ServerMessage::hasFloorChanged);
        place(changed.getFloorChanged().getSnapshot());
        return changed;
    }

    /** Along the row y = 144 of floor 2 to below studio door {@code slot} (door cells x = 144, 240, 336, 432). */
    void walkToDoor(int slot) throws Exception {
        walkTo(144 + (slot - 1) * 96, 144);
    }

    /** Along the current row to {@code targetX}, then to {@code targetY}, one tile per move. */
    void walkTo(int targetX, int targetY) throws Exception {
        while (x != targetX) {
            walk(x + Integer.signum(targetX - x) * 32, y);
        }
        while (y != targetY) {
            walk(x, y + Integer.signum(targetY - y) * 32);
        }
    }

    private void walk(int toX, int toY) throws Exception {
        send(ClientMessage.newBuilder()
                .setMove(Move.newBuilder().setX(toX).setY(toY).setMoving(false).setInputSeq(++inputSeq))
                .build());
        x = toX;
        y = toY;
        Thread.sleep(300);
    }

    void enter(String studioId, String password) throws Exception {
        send(ClientMessage.newBuilder()
                .setEnterStudio(EnterStudio.newBuilder().setStudioId(studioId).setPassword(password))
                .build());
    }

    /** Enters and returns the StudioEntered (fails on an error reply). */
    ServerMessage entered(String studioId, String password) throws Exception {
        enter(studioId, password);
        ServerMessage reply = next(m -> m.hasStudioEntered() || m.hasError());
        assertThat(reply.hasError())
                .as("entered, not %s", reply.getError().getCode())
                .isFalse();
        place(reply.getStudioEntered().getSnapshot());
        return reply;
    }

    void leave() throws Exception {
        send(ClientMessage.newBuilder()
                .setLeaveStudio(LeaveStudio.getDefaultInstance())
                .build());
    }

    void chat(String text) throws Exception {
        send(ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText(text))
                .build());
    }

    /** M5: asks for the state of the current playback channel. */
    void requestPlayback() throws Exception {
        send(ClientMessage.newBuilder()
                .setRequestPlayback(com.jeeklee.loft.protocol.v1.RequestPlayback.getDefaultInstance())
                .build());
    }

    void listFloors() throws Exception {
        send(ClientMessage.newBuilder()
                .setListFloors(ListFloors.getDefaultInstance())
                .build());
    }

    void place(Snapshot snapshot) {
        selfId = snapshot.getSelfUserId();
        for (Presence presence : snapshot.getPresencesList()) {
            if (presence.getUserId().equals(selfId)) {
                x = presence.getX();
                y = presence.getY();
            }
        }
    }

    /** The next message matching {@code wanted} within 5 s; others are skipped. */
    ServerMessage next(Predicate<ServerMessage> wanted) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (true) {
            long left = deadline - System.nanoTime();
            ServerMessage message = left > 0 ? received.poll(left, TimeUnit.NANOSECONDS) : null;
            assertThat(message).as("a matching server message within 5s").isNotNull();
            if (wanted.test(message)) {
                return message;
            }
        }
    }

    /** Every message up to and including the next one matching {@code last} (within 5 s), in arrival order. */
    List<ServerMessage> until(Predicate<ServerMessage> last) throws InterruptedException {
        List<ServerMessage> seen = new ArrayList<>();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (true) {
            long left = deadline - System.nanoTime();
            ServerMessage message = left > 0 ? received.poll(left, TimeUnit.NANOSECONDS) : null;
            assertThat(message).as("a matching server message within 5s").isNotNull();
            seen.add(message);
            if (last.test(message)) {
                return seen;
            }
        }
    }

    void assertNothing(Predicate<ServerMessage> unwanted, long millis) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        long left;
        while ((left = deadline - System.nanoTime()) > 0) {
            ServerMessage message = received.poll(left, TimeUnit.NANOSECONDS);
            if (message != null) {
                assertThat(unwanted.test(message)).as("unexpected %s", message).isFalse();
            }
        }
    }

    void drain() {
        received.clear();
    }

    void close() throws Exception {
        if (session.isOpen()) {
            session.close();
        }
    }
}
