package dev.jeeklee.loft.api.realtime;

import dev.jeeklee.loft.identity.domain.model.UserId;
import dev.jeeklee.loft.protocol.v1.ServerMessage;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.SessionLimitExceededException;
import org.springframework.web.socket.handler.WebSocketSessionDecorator;

/**
 * Open {@code /ws} sockets: the one place that sends to and closes them.
 *
 * <p><b>Serialized, time-limited sends (M1 review m5).</b> A socket allows one send at a time; a second concurrent
 * send (a Pong on the handler thread while the world actor broadcasts) would fail with {@code
 * IllegalStateException}. {@link #register} wraps each socket in a {@link ConcurrentWebSocketSessionDecorator}: one
 * thread writes, others queue behind it and return at once. Every writer goes through it — {@link #send} and every
 * close. A socket whose send blocks longer than {@link RealtimeProperties#sendTimeLimit()}, or whose queue grows past
 * {@link RealtimeProperties#sendBufferSizeLimit()}, is handed to {@link RealtimeSendOverflow} (default: close 4500,
 * the client reconnects and rehydrates from a snapshot) and gets no further messages.
 *
 * <p><b>Closes run off the caller's thread.</b> Closing writes a close frame, which a stalled client can hold up;
 * logout and account deletion call this from the HTTP request thread, so closes go to a dedicated executor and the
 * response does not wait for the client.
 *
 * <p><b>Revocation.</b> A socket is closed with {@link #UNAUTHENTICATED} when what admitted it is gone: the account
 * (deletion closes every socket of the {@link UserId}, all tabs and devices), the HTTP session (logout closes the
 * sockets opened with that session only), or — found by {@link RealtimeSessionSweep} — an expired session.
 */
@Slf4j
@Component
public class RealtimeConnections implements DisposableBean {

    /**
     * Close code for "the login behind this socket is gone" (logout, account deleted, session expired). 4401 mirrors
     * HTTP 401 in the application range 4000–4999. The client must not reconnect on it; it re-checks the session
     * instead.
     */
    public static final CloseStatus UNAUTHENTICATED = new CloseStatus(4401, "unauthenticated");

    private static final int CLOSE_ATTEMPTS = 1_000;
    private static final long CLOSE_RETRY_NANOS = 100_000;

    private final Map<String, Socket> sockets = new ConcurrentHashMap<>();
    private final int sendTimeLimitMillis;
    private final int sendBufferSizeLimitBytes;
    private final Executor closer;
    private final @Nullable ExecutorService ownedCloser;
    private final RealtimeSendOverflow overflow;

    @Autowired
    public RealtimeConnections(RealtimeProperties properties, ObjectProvider<RealtimeSendOverflow> overflow) {
        this(properties, newCloseExecutor(), overflow.getIfAvailable(() -> RealtimeSendOverflow.CLOSE));
    }

    /** For tests: {@code closer} runs the closes (e.g. {@code Runnable::run} to close inline). */
    RealtimeConnections(RealtimeProperties properties, Executor closer, RealtimeSendOverflow overflow) {
        this.sendTimeLimitMillis = Math.toIntExact(properties.sendTimeLimit().toMillis());
        this.sendBufferSizeLimitBytes =
                Math.toIntExact(properties.sendBufferSizeLimit().toBytes());
        this.closer = closer;
        this.ownedCloser = closer instanceof ExecutorService service ? service : null;
        this.overflow = overflow;
    }

    /**
     * Platform threads, not virtual: a close blocked on a stalled client may hold a monitor in the container's
     * WebSocket code and would pin (and with enough of them starve) the virtual-thread carriers.
     */
    private static ExecutorService newCloseExecutor() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "realtime-close-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Tracks a newly opened socket and returns the decorated session that every send and close must use. The
     * handler's callbacks keep receiving the raw session; {@link #send} looks the decorated one up by id.
     */
    public WebSocketSession register(WebSocketSession session) {
        CloseTracking tracked = new CloseTracking(session);
        Socket socket = new Socket(
                session,
                tracked,
                new ConcurrentWebSocketSessionDecorator(
                        tracked,
                        sendTimeLimitMillis,
                        sendBufferSizeLimitBytes,
                        ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE));
        sockets.put(session.getId(), socket);
        return socket.decorated;
    }

    public void remove(WebSocketSession session) {
        sockets.remove(session.getId());
    }

    /** The open sockets (decorated), for periodic checks. */
    public List<WebSocketSession> open() {
        return sockets.values().stream()
                .map(s -> (WebSocketSession) s.decorated)
                .toList();
    }

    /** Number of open sockets of {@code userId}. */
    public long count(UserId userId) {
        return sockets.values().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s.raw)))
                .count();
    }

    /**
     * Sends {@code message} to the socket. Never blocks behind another sender and never throws: a socket that is
     * gone, closing or failing drops the message (the client recovers through {@code seq} gaps and snapshots); one
     * over its limits goes to {@link RealtimeSendOverflow} once.
     */
    public void send(WebSocketSession session, ServerMessage message) {
        Socket socket = sockets.get(session.getId());
        if (socket == null) {
            log.debug("Dropped a message to realtime session {}: not open", session.getId());
            return;
        }
        try {
            socket.decorated.sendMessage(new BinaryMessage(message.toByteArray()));
        } catch (SessionLimitExceededException e) {
            log.warn("Realtime session {} is too slow: {}", session.getId(), e.getMessage());
            overflow.onSendOverflow(socket.decorated, this);
        } catch (IOException | IllegalStateException e) {
            // The connection is broken or closing; its afterConnectionClosed removes it.
            log.debug("Could not send to realtime session {}", session.getId(), e);
        }
    }

    public void closeUser(UserId userId) {
        close(sockets.values().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s.raw)))
                .toList());
    }

    public void closeHttpSession(String httpSessionId) {
        close(sockets.values().stream()
                .filter(s -> Objects.equals(httpSessionId, RealtimeSessionAttributes.httpSessionId(s.raw)))
                .toList());
    }

    /** Closes one socket with {@link #UNAUTHENTICATED}, off the caller's thread. */
    public void close(WebSocketSession session) {
        close(session, UNAUTHENTICATED);
    }

    /**
     * Closes one socket off the caller's thread. The socket leaves the registry only when it is actually closed
     * ({@link #remove}, from {@code afterConnectionClosed}); if the close fails it stays tracked, so a later
     * revocation can try again.
     */
    public void close(WebSocketSession session, CloseStatus status) {
        Socket socket = sockets.get(session.getId());
        if (socket != null) {
            close(socket, status);
        }
    }

    private void close(List<Socket> targets) {
        targets.forEach(socket -> close(socket, UNAUTHENTICATED));
    }

    private void close(Socket socket, CloseStatus status) {
        try {
            closer.execute(() -> closeNow(socket, status));
        } catch (RejectedExecutionException e) {
            log.warn("Could not schedule closing realtime session {} (shutting down)", socket.raw.getId());
        }
    }

    private void closeNow(Socket socket, CloseStatus status) {
        try {
            if (socket.closeFailed) {
                // The decorator ignores every close after its first one, even a failed one: retry on the raw session.
                socket.raw.close(status);
                return;
            }
            // The decorator's close also stops its flushing. It returns without closing while a sender holds its
            // close lock (checking the send limits), so retry until the close reaches the socket.
            for (int attempt = 0; attempt < CLOSE_ATTEMPTS && !socket.tracked.closeCalled; attempt++) {
                socket.decorated.close(status);
                if (!socket.tracked.closeCalled) {
                    LockSupport.parkNanos(CLOSE_RETRY_NANOS);
                }
            }
            if (!socket.tracked.closeCalled) {
                socket.tracked.close(status);
            }
        } catch (IOException | RuntimeException e) {
            socket.closeFailed = true;
            log.warn("Could not close realtime session {}", socket.raw.getId(), e);
        }
    }

    @Override
    public void destroy() {
        if (ownedCloser != null) {
            // A close stuck on a stalled client must not hold up shutdown.
            ownedCloser.shutdownNow();
        }
    }

    private static final class Socket {
        final WebSocketSession raw;
        final CloseTracking tracked;
        final ConcurrentWebSocketSessionDecorator decorated;
        volatile boolean closeFailed;

        Socket(WebSocketSession raw, CloseTracking tracked, ConcurrentWebSocketSessionDecorator decorated) {
            this.raw = raw;
            this.tracked = tracked;
            this.decorated = decorated;
        }
    }

    /** Sits between the concurrent decorator and the raw session to tell whether a close reached the socket. */
    private static final class CloseTracking extends WebSocketSessionDecorator {
        volatile boolean closeCalled;

        CloseTracking(WebSocketSession delegate) {
            super(delegate);
        }

        @Override
        public void close(CloseStatus status) throws IOException {
            closeCalled = true;
            super.close(status);
        }
    }
}
