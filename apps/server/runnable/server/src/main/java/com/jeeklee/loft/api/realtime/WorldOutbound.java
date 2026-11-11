package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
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
 * never dropped by a resync), and only while voice is on ({@code loft.features.voice}, Ruling R17); off, nothing
 * reaches the wire. The actor produces a set only in a tick after the command that sent the listener's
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
    }

    private final WorldMessages messages;
    private final Sender sender;
    private final Executor io;
    private final int resyncDepth;
    private final int closeDepth;
    private final Listener listener;
    /** {@code loft.features.studios}: the FloorsChanged hint reaches clients only while it is on (rule 11). */
    private final boolean studios;
    /** {@code loft.features.voice}: audible sets reach clients only while it is on (Ruling R17). */
    private final boolean voice;

    private final Map<ConnectionId, Outlet> outlets = new ConcurrentHashMap<>();
    /** Old connection → the one that took it over (a second tab, 4409); see {@link #replace}. */
    private final Map<ConnectionId, ConnectionId> successors = new ConcurrentHashMap<>();

    public WorldOutbound(
            WorldMessages messages, Sender sender, Executor io, int resyncDepth, int closeDepth, Listener listener) {
        this(messages, sender, io, resyncDepth, closeDepth, listener, false);
    }

    public WorldOutbound(
            WorldMessages messages,
            Sender sender,
            Executor io,
            int resyncDepth,
            int closeDepth,
            Listener listener,
            boolean studios) {
        this(messages, sender, io, resyncDepth, closeDepth, listener, studios, false);
    }

    /** {@code studios} and {@code voice}: {@code loft.features.studios} and {@code loft.features.voice}. */
    public WorldOutbound(
            WorldMessages messages,
            Sender sender,
            Executor io,
            int resyncDepth,
            int closeDepth,
            Listener listener,
            boolean studios,
            boolean voice) {
        if (resyncDepth < 1 || closeDepth <= resyncDepth) {
            throw new IllegalArgumentException("Need 1 <= resyncDepth < closeDepth");
        }
        this.messages = messages;
        this.sender = sender;
        this.io = io;
        this.resyncDepth = resyncDepth;
        this.closeDepth = closeDepth;
        this.listener = listener;
        this.studios = studios;
        this.voice = voice;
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
    int depth(ConnectionId connection) {
        Outlet outlet = outlets.get(connection);
        if (outlet == null) {
            return 0;
        }
        synchronized (outlet) {
            return outlet.queue.size();
        }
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
        if (reply instanceof WorldReply.FloorsChanged && !studios) {
            // Rule 11: with loft.features.studios off nothing new reaches clients; the actor produces the hint anyway.
            return;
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
            ConnectionId to, WorldReply reply, com.jeeklee.loft.world.application.port.PerformState state) {
        Outlet outlet = outlets.get(to);
        if (outlet == null) return;
        synchronized (outlet) {
            outlet.offer(messages.reply(reply), Kind.BASELINE);
            outlet.offer(messages.performState(state), Kind.DIRECT);
        }
        listener.baseline(outlet.user, to);
    }

    @Override
    public void performState(com.jeeklee.loft.world.application.port.PerformState state) {
        for (ConnectionId to : state.recipients()) direct(to, messages.performState(state));
    }

    @Override
    public void audibleSet(AudibleSet update) {
        if (!voice) {
            return; // R17: voice is dark, nothing on the wire
        }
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
        final ArrayDeque<Entry> queue = new ArrayDeque<>();
        Mode mode = Mode.NORMAL;
        /** Floor events dropped since the snapshot was asked for; a lost request is asked again. */
        int droppedWhileAwaiting;

        boolean draining;
        boolean overflowed;

        Outlet(WebSocketSession socket, ParticipantId user, ConnectionId connection) {
            this.socket = socket;
            this.user = user;
            this.connection = connection;
        }

        void offer(ServerMessage message, Kind kind) {
            boolean startDrain = false;
            boolean overflow = false;
            boolean askAgain = false;
            synchronized (this) {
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
                    queue.addLast(new Entry(message, kind == Kind.FLOOR_EVENT));
                    if (queue.size() > resyncDepth && mode == Mode.NORMAL) {
                        queue.removeIf(Entry::floorEvent);
                        mode = Mode.BEHIND;
                        log.info(
                                "World socket {} fell behind; dropping its floor events until a fresh snapshot",
                                connection);
                    }
                    if (queue.size() > closeDepth) {
                        overflowed = true;
                        queue.clear();
                        overflow = true;
                    }
                    startDrain = !overflow && !draining && !queue.isEmpty();
                    if (startDrain) {
                        draining = true;
                    }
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
            if (startDrain) {
                try {
                    io.execute(this::drain);
                } catch (RejectedExecutionException e) {
                    synchronized (this) {
                        draining = false; // shutting down
                    }
                }
            }
        }

        private void drain() {
            boolean askForSnapshot = false;
            while (true) {
                Entry next;
                synchronized (this) {
                    next = queue.pollFirst();
                    if (next == null) {
                        draining = false;
                        if (mode == Mode.BEHIND && !overflowed) {
                            mode = Mode.AWAITING_SNAPSHOT;
                            droppedWhileAwaiting = 0;
                            askForSnapshot = true;
                        }
                        break;
                    }
                }
                try {
                    sender.send(socket, next.message());
                } catch (RuntimeException e) {
                    log.debug("Could not send to world socket {}", connection, e);
                }
            }
            if (askForSnapshot && outlets.get(connection) == this) {
                listener.resync(user, connection);
            }
        }
    }
}
