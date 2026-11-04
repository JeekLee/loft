package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * The channel state for one socket (M5 P6): right after its baseline (Ruling R3/R23: StudioEntered, a floor-1
 * Snapshot or FloorChanged, a StudioExited onto floor 1, also a resync snapshot) and in reply to {@code
 * RequestPlayback}.
 *
 * <p>The channel is read from the audience copy, which the actor publishes before the baseline is queued; the state
 * comes from {@link PlaybackEngine#stateOf}, which may read the database on a channel's first look, so it runs on the
 * {@code playback-push} thread, never on the actor (Ruling R24). One thread keeps the answers for a socket in order;
 * each is queued on the socket's world queue, behind its baseline. Any state published meanwhile went to the audience
 * copy that already had this socket, and {@code stateOf} returns that state or a newer one, so nothing is missed.
 *
 * <p>Ruling R19: a request that cannot be served (flag off, nowhere with music, a channel closed by a revoke) gets the
 * EMPTY state, never an Error.
 */
@Slf4j
@Component
public class PlaybackRequests implements DisposableBean {

    private static final int QUEUE_CAPACITY = 4096;

    private final WorldRuntime world;
    private final PlaybackEngine engine;
    private final PlaybackMessages messages;
    private final boolean enabled;
    private final ExecutorService pushes = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE_CAPACITY), daemon("playback-push"));

    public PlaybackRequests(WorldRuntime world, PlaybackEngine engine, PlaybackPushes pushes) {
        this.world = world;
        this.engine = engine;
        this.messages = pushes.messages();
        this.enabled = pushes.enabled();
        if (enabled) {
            world.onBaseline(this::afterBaseline);
        }
    }

    /** A client's {@code RequestPlayback}: the state of its current channel, or the EMPTY state. */
    public void request(WebSocketSession socket) {
        ConnectionId connection = new ConnectionId(socket.getId());
        UserId userId = RealtimeSessionAttributes.userId(socket);
        if (!enabled || userId == null) {
            world.outbound().direct(connection, ServerMessages.emptyPlayback());
            return;
        }
        ParticipantId user = new ParticipantId(userId.value());
        submit(connection, () -> {
            Optional<ChannelId> channel = world.audience().spaceOf(user).map(PlaybackPushes::channelOf);
            ServerMessage state = channel.map(this::stateOf).orElse(null);
            if (state == null) {
                log.debug("RequestPlayback from {} where no music plays; replying with the empty state", connection);
            }
            world.outbound().direct(connection, state != null ? state : ServerMessages.emptyPlayback());
        });
    }

    /** On the actor thread: resolve the channel now (cheap), fetch and queue its state on {@code playback-push}. */
    private void afterBaseline(ParticipantId user, ConnectionId connection) {
        world.audience()
                .spaceOf(user)
                .map(PlaybackPushes::channelOf)
                .ifPresent(channel -> submit(connection, () -> {
                    ServerMessage state = stateOf(channel);
                    if (state != null) {
                        world.outbound().direct(connection, state);
                    }
                }));
    }

    /** The channel's state, null for a channel closed in this run (a revoked or returned studio, PLY-010). */
    private @Nullable ServerMessage stateOf(ChannelId channel) {
        try {
            return messages.state(engine.stateOf(channel));
        } catch (AbstractException e) {
            if (e.errorCode() == PlaybackErrorCode.CHANNEL_NOT_FOUND) {
                return null;
            }
            throw e;
        }
    }

    private void submit(ConnectionId connection, Runnable task) {
        try {
            pushes.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    log.warn("Could not send the playback state to {}", connection, e);
                }
            });
        } catch (RejectedExecutionException e) {
            // Full (or shutting down): the client asks again (RequestPlayback) when a song ends without news.
            log.warn("Playback push queue full; dropped the state for {}", connection);
        }
    }

    @Override
    public void destroy() {
        pushes.shutdownNow();
    }

    private static java.util.concurrent.ThreadFactory daemon(String name) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, name + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
