package com.jeeklee.loft.world.infrastructure.external.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeSendQueue;
import com.jeeklee.loft.world.application.dto.AudibleSet;
import com.jeeklee.loft.world.application.dto.FloorBroadcast;
import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.port.WorldWireDelivery.Fence;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

/**
 * The world actor's outbound side ({@link WorldOutbox}) and its view of live sockets ({@link WorldConnections}).
 *
 * <p><b>Never blocks the actor (Rulings R19/R20, Review Focus 4).</b> {@link #reply} and {@link #broadcast} run on the
 * actor thread: they turn the event into one protobuf message (built once per broadcast, shared by every recipient),
 * append it to each recipient socket's own queue and return. Each socket's queue is drained by one task at a time on
 * the I/O executor, which calls {@link Sender} ({@link RealtimeConnections#send} in production, which may block up to
 * the send time limit on a stalled client). So a stalled socket holds one I/O thread and its own queue, never the
 * actor or another socket.
 *
 * <p><b>Falling behind.</b> When a socket's queue grows past {@code resyncDepth}, its queued floor events (seq ≥ 1) are
 * dropped and further floor events are dropped too: the client will get a fresh Snapshot instead of the backlog. Once
 * the queue has drained (the client keeps up again) the socket asks for that snapshot ({@link
 * Listener#resync}, i.e. a {@code RequestSnapshot} to the actor). Floor events the actor sequences before answering are
 * covered by the snapshot, so they stay dropped until the Snapshot (or a FloorChanged, also a full baseline) for this
 * socket arrives; from then on everything is delivered again, gap-free from the client's point of view. The wait has
 * two exits besides the snapshot: a {@code WLD-002} reply (the actor does not know the connection as joined, so no
 * snapshot will come and no floor events either), and, if the request was lost, asking again after another {@code
 * resyncDepth} of dropped floor events. Direct replies
 * are never dropped; a socket whose queue still exceeds {@code closeDepth} (a client that stays stalled while its
 * replies pile up) is handed to {@link Listener#overflow} once (close 4500).
 *
 * <p><b>Bubbles and emotes (Ruling R3)</b> are broadcasts with {@code seq = 0}: the actor already left everyone in a
 * blocked pair with the sender out of {@code recipients} (the only source of truth; not filtered again here), and the
 * frame is built once for all of them like any broadcast.
 *
 * <p><b>Audible sets (M3 V5)</b> go to the listener's own connection only, as a direct message ({@code seq = 0},
 * never dropped by a resync). The actor produces a set only in a tick after the command that sent the listener's
 * Snapshot/FloorChanged/StudioEntered, and each socket's queue is FIFO, so the set always follows the baseline it
 * belongs to on the wire (the client resets its set version on those, V6).
 */
@Slf4j
public final class WorldOutbound implements WorldOutbox, WorldConnections {

    /** Writes one message to a socket; may block (bounded by the send time limit). */
    @FunctionalInterface
    public interface Sender {
        void send(WebSocketSession socket, ServerMessage message);
    }

    /** What the queues ask of the rest of the adapter. Called on an I/O or the actor thread: must only enqueue. */
    public interface Listener {
        /** The socket fell behind and has drained: ask the actor for a fresh snapshot of its floor. */
        void resync(ParticipantId user, ConnectionId connection);

        /** The socket stays stalled while its direct replies pile up: close it (4500). */
        void overflow(WebSocketSession socket);

        /** The actor refused this connection's join (the building is full): it is not in the world. */
        default void joinRefused(ParticipantId user, ConnectionId connection) {}

        /**
         * A baseline (Snapshot, FloorChanged, StudioEntered, StudioExited) was just queued for {@code connection} (M5
         * P6, Ruling R3: playback queues the channel state right behind it). Called on the actor thread.
         */
        default void baseline(ParticipantId user, ConnectionId connection) {}

        /** A stage began or ended in the world (M22 FWS). Called on the actor thread: must only hand off. */
        default void stageChanged(com.jeeklee.loft.world.application.dto.StageChange change) {}
    }

    private final WorldMessages messages;
    private final Sender sender;
    private final Executor io;
    private final int resyncDepth;
    private final int closeDepth;
    private final Listener listener;

    private final Map<ConnectionId, Outlet> outlets = new ConcurrentHashMap<>();
    /** Old connection → the one that took it over (a second tab, 4409); see {@link #replace}. */
    private final Map<ConnectionId, ConnectionId> successors = new ConcurrentHashMap<>();

    private final java.util.concurrent.atomic.AtomicLong generations = new java.util.concurrent.atomic.AtomicLong();

    public @Nullable Fence fence(ConnectionId connection) {
        Outlet outlet = outlets.get(connection);
        if (outlet == null) return null;
        synchronized (outlet.queue) {
            return new Fence(outlet.generation, outlet.epoch, outlet.baselineScope);
        }
    }

    /** Check the connection generation and baseline epoch in the same critical section as enqueue. */
    public void direct(ConnectionId connection, Fence fence, ServerMessage message) {
        Outlet outlet = outlets.get(connection);
        if (outlet == null) return;
        synchronized (outlet.queue) {
            if (outlets.get(connection) == outlet
                    && !successors.containsKey(connection)
                    && outlet.generation == fence.generation()
                    && outlet.epoch == fence.epoch()) outlet.offer(message, Kind.DIRECT);
        }
    }

    public WorldOutbound(
            WorldMessages messages, Sender sender, Executor io, int resyncDepth, int closeDepth, Listener listener) {
        if (resyncDepth < 1 || closeDepth <= resyncDepth) {
            throw new IllegalArgumentException("Need 1 <= resyncDepth < closeDepth");
        }
        this.messages = messages;
        this.sender = sender;
        this.io = io;
        this.resyncDepth = resyncDepth;
        this.closeDepth = closeDepth;
        this.listener = listener;
    }

    /** Starts delivering to {@code socket} (an open, logged-in socket of {@code user}); returns its connection id. */
    public ConnectionId open(WebSocketSession socket, ParticipantId user) {
        ConnectionId connection = new ConnectionId(socket.getId());
        outlets.put(connection, new Outlet(socket, user, connection));
        return connection;
    }

    /** The socket closed: stop delivering, forget what is queued. */
    public void closed(ConnectionId connection) {
        outlets.remove(connection);
        successors.values().removeIf(connection::equals);
    }

    /**
     * {@code current} took over from {@code previous} (same user, second tab). Until the actor re-binds the presence,
     * the old connection counts as alive while its successor is, so the periodic check starts no grace for it.
     */
    public void replace(ConnectionId previous, ConnectionId current) {
        if (!previous.equals(current)) {
            successors.put(previous, current);
        }
    }

    public @Nullable WebSocketSession socket(ConnectionId connection) {
        Outlet outlet = outlets.get(connection);
        return outlet == null ? null : outlet.socket;
    }

    /** Messages waiting in the socket's queue (tests and diagnostics). */
    public int depth(ConnectionId connection) {
        Outlet outlet = outlets.get(connection);
        if (outlet == null) {
            return 0;
        }
        return outlet.queue.depth();
    }

    @Override
    public boolean isOpen(ConnectionId connection) {
        ConnectionId current = connection;
        for (int hops = 0; hops < 8; hops++) {
            if (outlets.containsKey(current)) {
                return true;
            }
            ConnectionId next = successors.get(current);
            if (next == null) {
                return false;
            }
            current = next;
        }
        return false;
    }

    @Override
    public void reply(ConnectionId to, WorldReply reply) {
        Outlet outlet = outlets.get(to);
        if (outlet == null) {
            return; // closed meanwhile; the client recovers through a snapshot
        }
        Kind kind;
        if (reply instanceof WorldReply.Snapshot
                || reply instanceof WorldReply.FloorChanged
                || reply instanceof WorldReply.StudioEntered
                || reply instanceof WorldReply.StudioExited
                || reply instanceof WorldReply.StudioRedesigned) {
            kind = Kind.BASELINE;
        } else if (reply instanceof WorldReply.Rejected r && r.code() == WorldErrorCode.NOT_JOINED) {
            kind = Kind.NOT_JOINED;
        } else {
            kind = Kind.DIRECT;
        }
        if (reply instanceof WorldReply.Rejected r && r.code() == WorldErrorCode.WORLD_FULL) {
            listener.joinRefused(outlet.user, to);
        }
        outlet.offer(messages.reply(reply), kind);
        // A redesign repairs the room baseline but must not request another playback push.
        if (kind == Kind.BASELINE && !(reply instanceof WorldReply.StudioRedesigned)) {
            listener.baseline(outlet.user, to);
        }
    }

    @Override
    public void broadcast(FloorBroadcast broadcast) {
        ServerMessage message = messages.broadcast(broadcast);
        for (ConnectionId to : broadcast.recipients()) {
            Outlet outlet = outlets.get(to);
            if (outlet != null) {
                outlet.offer(message, Kind.FLOOR_EVENT);
            }
        }
    }

    @Override
    public void roomBaseline(
            ConnectionId to, WorldReply reply, com.jeeklee.loft.world.application.dto.PerformState state) {
        Outlet outlet = outlets.get(to);
        if (outlet == null) return;
        synchronized (outlet.queue) {
            outlet.offer(messages.reply(reply), Kind.BASELINE);
            outlet.offer(messages.performState(state), Kind.DIRECT);
        }
        listener.baseline(outlet.user, to);
    }

    @Override
    public void performState(com.jeeklee.loft.world.application.dto.PerformState state) {
        for (ConnectionId to : state.recipients()) direct(to, messages.performState(state));
    }

    @Override
    public void stageChanged(com.jeeklee.loft.world.application.dto.StageChange change) {
        listener.stageChanged(change);
    }

    @Override
    public void audibleSet(AudibleSet update) {
        Outlet outlet = outlets.get(update.connection());
        if (outlet != null) {
            outlet.offer(messages.audibleSet(update), Kind.DIRECT);
        }
    }

    /** Sends a message produced outside the actor (an adapter-side WLD error) through the socket's queue, in order. */
    public void direct(ConnectionId to, ServerMessage message) {
        Outlet outlet = outlets.get(to);
        if (outlet != null) {
            outlet.offer(message, Kind.DIRECT);
        }
    }

    /**
     * Sends a message produced outside the actor to every open socket of {@code user} (a live studio notice, M4 S5),
     * whether or not it has joined the world; returns how many sockets it was queued for.
     */
    public int toUser(ParticipantId user, ServerMessage message) {
        int queued = 0;
        for (Outlet outlet : outlets.values()) {
            if (outlet.user.equals(user)) {
                outlet.offer(message, Kind.DIRECT);
                queued++;
            }
        }
        return queued;
    }

    /** Direct hint to every connection, including tabs which have not joined the world. */
    public void toAll(ServerMessage message) {
        for (Outlet outlet : outlets.values()) outlet.offer(message, Kind.DIRECT);
    }

    private enum Mode {
        /** Everything is delivered. */
        NORMAL,
        /** Fell behind: floor events are dropped until the queue drains. */
        BEHIND,
        /** Drained and asked for a snapshot: floor events are dropped until it arrives. */
        AWAITING_SNAPSHOT
    }

    /** What a queued message is to the resync state machine. */
    private enum Kind {
        /** A floor broadcast (seq >= 1): dropped while the socket waits for a snapshot. */
        FLOOR_EVENT,
        /** A Snapshot, FloorChanged, StudioEntered or StudioExited: a full baseline, ends any wait. */
        BASELINE,
        /** WLD-002: the actor does not know this connection as joined, so no snapshot will come; ends the wait. */
        NOT_JOINED,
        /** Any other direct reply. */
        DIRECT
    }

    private record Entry(ServerMessage message, boolean floorEvent) {}

    /** One socket's queue. Its lock is held only to touch the queue, never during a write. */
    private final class Outlet {
        final WebSocketSession socket;
        final ParticipantId user;
        final ConnectionId connection;
        final RealtimeSendQueue<Entry> queue;
        final long generation = generations.incrementAndGet();
        long epoch;

        @Nullable
        String baselineScope;

        Mode mode = Mode.NORMAL;
        /** Floor events dropped since the snapshot was asked for; a lost request is asked again. */
        int droppedWhileAwaiting;

        boolean overflowed;

        Outlet(WebSocketSession socket, ParticipantId user, ConnectionId connection) {
            this.socket = socket;
            this.user = user;
            this.connection = connection;
            this.queue = new RealtimeSendQueue<>(
                    connection.value(), io, entry -> sender.send(socket, entry.message()), this::onEmpty);
        }

        void offer(ServerMessage message, Kind kind) {
            boolean startDrain = false;
            boolean overflow = false;
            boolean askAgain = false;
            synchronized (queue) {
                if (kind == Kind.BASELINE) {
                    String scope = !message.getScope().getStudioId().isEmpty()
                            ? "studio:" + message.getScope().getStudioId()
                            : message.getScope().getFloorId().isEmpty()
                                    ? null
                                    : "floor:" + message.getScope().getFloorId();
                    // Same-space baselines (including redesigns) do not obsolete a pending playback reply.
                    if (!java.util.Objects.equals(baselineScope, scope)) epoch++;
                    baselineScope = scope;
                }
                if (overflowed) {
                    return;
                }
                if (kind == Kind.BASELINE || (kind == Kind.NOT_JOINED && mode == Mode.AWAITING_SNAPSHOT)) {
                    // A baseline ends any wait; WLD-002 means no snapshot will come (an unjoined connection gets no
                    // floor events), so there is nothing to wait for either.
                    mode = Mode.NORMAL;
                }
                if (kind == Kind.FLOOR_EVENT && mode != Mode.NORMAL) {
                    // Covered by the snapshot this socket will get. If that request was lost, ask again after
                    // another depth of dropped events instead of dropping forever.
                    if (mode == Mode.AWAITING_SNAPSHOT && ++droppedWhileAwaiting > resyncDepth) {
                        droppedWhileAwaiting = 0;
                        askAgain = true;
                    }
                } else {
                    queue.append(new Entry(message, kind == Kind.FLOOR_EVENT));
                    if (queue.depth() > resyncDepth && mode == Mode.NORMAL) {
                        queue.removeIf(Entry::floorEvent);
                        mode = Mode.BEHIND;
                        log.info(
                                "World socket {} fell behind; dropping its floor events until a fresh snapshot",
                                connection);
                    }
                    if (queue.depth() > closeDepth) {
                        overflowed = true;
                        queue.clear();
                        overflow = true;
                    }
                    startDrain = !overflow && queue.reserveDrain();
                }
            }
            if (askAgain) {
                log.info("World socket {} got no snapshot yet; asking again", connection);
                listener.resync(user, connection);
            }
            if (overflow) {
                log.warn("World socket {} stays stalled with {}+ queued replies; closing it", connection, closeDepth);
                listener.overflow(socket);
                return;
            }
            if (startDrain) queue.drainAsync();
        }

        /** Called by the transport while holding the queue lock; only world owns recovery policy. */
        private Runnable onEmpty() {
            if (mode == Mode.BEHIND && !overflowed) {
                mode = Mode.AWAITING_SNAPSHOT;
                droppedWhileAwaiting = 0;
                return () -> {
                    if (outlets.get(connection) == this) listener.resync(user, connection);
                };
            }
            return () -> {};
        }
    }
}
