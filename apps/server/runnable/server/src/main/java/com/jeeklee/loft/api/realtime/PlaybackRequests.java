package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.application.service.PerformMarginService;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.PerformMarginReport;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.support.realtime.RealtimeRouteRegistrar;
import com.jeeklee.loft.shared.support.realtime.RealtimeRoutes;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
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
 * <p>Ruling R19: a request that cannot be served (nowhere with music, a channel closed by a revoke) gets the
 * EMPTY state, never an Error. Ruling R37: so does a request or baseline push whose state cannot be read (a database
 * error on a channel's first look): an answer, never silence; the client asks again on its own triggers.
 *
 * <p>Flood control (Ruling R37, review P6 M1): a RequestPlayback frame spends the socket's existing inbound budget
 * ({@link WorldGateway#admit}, which the handler calls for every frame before decoding) like any other command; there
 * is no separate limiter.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlaybackRequests
        implements RealtimeRouteRegistrar, org.springframework.beans.factory.InitializingBean, DisposableBean {

    private static final int QUEUE_CAPACITY = 4096;

    private final WorldRealtime worldRealtime;
    private final PlaybackEngine playbackEngine;
    private final PerformMarginService performMarginService;
    private final PlaybackMetrics playbackMetrics;
    private final PlaybackMessages playbackMessages;
    private final ThreadPoolExecutor pushes = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE_CAPACITY), daemon("playback-push"));

    @Override
    public void register(RealtimeRoutes.Builder routes) {
        registerRoutes(routes, this::request, this::margin);
    }

    static void registerRoutes(
            RealtimeRoutes.Builder routes,
            java.util.function.Consumer<WebSocketSession> playback,
            java.util.function.BiConsumer<WebSocketSession, PerformMarginReport> margins) {
        routes.register(ClientMessage.BodyCase.REQUEST_PLAYBACK, (socket, message) -> playback.accept(socket))
                .register(
                        ClientMessage.BodyCase.PERFORM_MARGIN_REPORT,
                        (socket, message) -> margins.accept(socket, message.getPerformMarginReport()));
    }

    /** A client's {@code RequestPlayback}: the state of its current channel, or the EMPTY state. */
    public void request(WebSocketSession socket) {
        ConnectionId connection = new ConnectionId(socket.getId());
        String rawUserId = RealtimeSessionAttributes.userId(socket);
        UserId userId = rawUserId == null ? null : new UserId(rawUserId);
        if (userId == null) {
            worldRealtime.outbound().direct(connection, ServerMessages.emptyPlayback());
            return;
        }
        ParticipantId user = new ParticipantId(userId.value());
        submit(connection, () -> {
            Optional<ChannelId> channel = worldRealtime.audience().spaceOf(user).map(PlaybackPushes::channelOf);
            ServerMessage state = channel.map(c -> stateOrEmpty(c, connection)).orElse(null);
            if (state == null) {
                log.debug("RequestPlayback from {} where no music plays; replying with the empty state", connection);
            }
            worldRealtime.outbound().direct(connection, state != null ? state : ServerMessages.emptyPlayback());
        });
    }

    /** 122 runs on the bounded playback executor, never the actor or its baseline callback. */
    public void margin(WebSocketSession socket, PerformMarginReport report) {
        String rawUserId = RealtimeSessionAttributes.userId(socket);
        UserId userId = rawUserId == null ? null : new UserId(rawUserId);
        if (userId == null) {
            return;
        }
        ParticipantId user = new ParticipantId(userId.value());
        ConnectionId connection = new ConnectionId(socket.getId());
        submit(
                connection,
                () -> worldRealtime.audience().spaceOf(user).ifPresent(space -> {
                    if (!worldRealtime.audience().connections(space).contains(connection)) {
                        return;
                    }
                    ChannelId channel = PlaybackPushes.channelOf(space);
                    performMarginService.report(
                            channel,
                            new MemberId(userId.value()),
                            report.getItemId(),
                            Integer.toUnsignedLong(report.getChunks()),
                            Integer.toUnsignedLong(report.getLateChunks()),
                            report.getMinMarginMs(),
                            report.getP01MarginMs());
                }));
    }

    /** On the actor thread: resolve the channel now (cheap), fetch and queue its state on {@code playback-push}. */
    private void afterBaseline(ParticipantId user, ConnectionId connection) {
        worldRealtime
                .audience()
                .spaceOf(user)
                .map(PlaybackPushes::channelOf)
                .ifPresent(channel -> submit(connection, () -> {
                    ServerMessage state = stateOrEmpty(channel, connection);
                    if (state != null) {
                        worldRealtime.outbound().direct(connection, state);
                    }
                }));
    }

    /** The channel's state, null for a channel closed in this run (a revoked or returned studio, PLY-010). */
    private @Nullable ServerMessage stateOf(ChannelId channel) {
        try {
            return playbackMessages.state(playbackEngine.stateOf(channel));
        } catch (AbstractException e) {
            if (e.errorCode() == PlaybackErrorCode.CHANNEL_NOT_FOUND) {
                return null;
            }
            throw e;
        }
    }

    /**
     * {@link #stateOf}, or the EMPTY state when it cannot be read (Ruling R37: never silence); null for a closed
     * channel.
     */
    private @Nullable ServerMessage stateOrEmpty(ChannelId channel, ConnectionId connection) {
        try {
            return stateOf(channel);
        } catch (RuntimeException e) {
            log.warn("Could not read the playback state of {} for {}; sending the empty state", channel, connection, e);
            return ServerMessages.emptyPlayback();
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
            playbackMetrics.pushDropped();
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

    @Override
    public void afterPropertiesSet() {
        playbackMetrics.pushQueue(() -> pushes.getQueue().size());
        worldRealtime.onBaseline(this::afterBaseline);
    }
}
