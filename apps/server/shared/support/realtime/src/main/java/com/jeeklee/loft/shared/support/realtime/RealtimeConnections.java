package com.jeeklee.loft.shared.support.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.SessionLimitExceededException;
import org.springframework.web.socket.handler.WebSocketSessionDecorator;

/**
 * Open {@code /ws} sockets: the one place that sends to and closes them.
 *
 * <p><b>Serialized, time-limited sends (M1 review m5).</b> A socket allows one send at a time; a second concurrent
 * send (a Pong on the handler thread while the world actor broadcasts) would fail with {@code
 * IllegalStateException}. {@link #register} wraps each socket in a {@link ConcurrentWebSocketSessionDecorator}: the
 * caller that finds the socket idle performs the write itself (and flushes what queued meanwhile); callers arriving
 * during a write queue their message and return at once. Every writer goes through it — {@link #send} and every
 * close. While a write is in progress, a socket whose write has taken longer than {@link
 * RealtimeProperties#sendTimeLimit()}, or whose queue grows past {@link RealtimeProperties#sendBufferSizeLimit()}, is
 * handed to {@link RealtimeSendOverflow} (default: close 4500, the client reconnects and rehydrates from a snapshot)
 * and gets no further messages. Overflow is terminal.
 *
 * <p><b>The writing caller blocks, bounded by the send time limit (Ruling R19).</b> The decorator does not interrupt
 * the thread doing the write; only the container's blocking-send timeout does. {@link #register} sets it per socket
 * (Tomcat user property {@value #TOMCAT_BLOCKING_SEND_TIMEOUT}) to {@link RealtimeProperties#sendTimeLimit()}, so no
 * write — data or close frame — blocks longer than that. Never call {@link #send} from the world actor or tick
 * thread: it may be the writing caller and block up to the limit. W5 hands broadcasts to an I/O executor.
 *
 * <p><b>Closes run off the caller's thread.</b> Closing writes a close frame, which a stalled client can hold up;
 * logout and account deletion call this from the HTTP request thread, so closes go to a dedicated executor and the
 * response does not wait for the client.
 *
 * <p><b>Revocation.</b> A socket is closed with {@link #UNAUTHENTICATED} when what admitted it is gone: the account
 * (deletion closes every socket of the {@link String}, all tabs and devices), the HTTP session (logout closes the
 * sockets opened with that session only), or — found by {@link RealtimeSessionSweep} — an expired session.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeConnections implements DisposableBean {

    /** Intentional pagehide without bfcache: silent 10 s leave grace, no away (M9 R36). */
    public static final CloseStatus LEAVING = new CloseStatus(4000, "leaving");

    /**
     * Close code for "the login behind this socket is gone" (logout, account deleted, session expired). 4401 mirrors
     * HTTP 401 in the application range 4000–4999. The client must not reconnect on it; it re-checks the session
     * instead.
     */
    public static final CloseStatus UNAUTHENTICATED = new CloseStatus(4401, "unauthenticated");

    /**
     * Close code for "the same account joined the world from another socket" (a second tab or device; one socket =
     * one presence, M2 W5). 4409 mirrors HTTP 409. The client must not reconnect on it, or two tabs would keep
     * replacing each other.
     */
    public static final CloseStatus REPLACED = new CloseStatus(4409, "replaced");

    /**
     * Close code for "this socket kept sending more frames than its budget" (Ruling R34): the standard 1008 policy
     * violation. The client treats it as a normal close and reconnects with its backoff.
     */
    public static final CloseStatus FLOODING = CloseStatus.POLICY_VIOLATION;

    /**
     * Close code for "the world's mailbox is full, this socket's command was refused" (Ruling R34): the standard 1013
     * try again later. The client treats it as a normal close and reconnects with its backoff.
     */
    public static final CloseStatus OVERLOADED = CloseStatus.SERVICE_OVERLOAD;

    /**
     * Tomcat's per-session blocking-send timeout (milliseconds, a {@code Long} in the native session's user
     * properties; default 20s). Read by the container on every blocking write, including the close frame.
     */
    public static final String TOMCAT_BLOCKING_SEND_TIMEOUT = "org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT";

    /**
     * Threads that run closes. A close stalled on a dead client holds one for at most the send time limit (the
     * blocking-send timeout above); more closes queue. 16 threads vs the building's capacity of 50: closing every
     * socket of a full building with all clients stalled takes about 4 × send-time-limit (20s at the default).
     */
    static final int CLOSE_THREADS = 16;

    /** The decorator's close is skipped while a sender holds its close lock (briefly); then the fallback closes. */
    private static final int CLOSE_ATTEMPTS = 30;

    private static final long CLOSE_RETRY_NANOS = 100_000;

    public static final String AUTH_TICKET = "loft.authTicket";
    private final AuthRegistrationFence fence = new AuthRegistrationFence(8192);
    private final java.util.concurrent.ScheduledExecutorService authTimers =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                var t = new Thread(r, "auth-expiry");
                t.setDaemon(true);
                return t;
            });
    private final Map<String, AuthSocketExpiry> expiries = new ConcurrentHashMap<>();

    public AuthRegistrationFence.Ticket beginHandshake() {
        return fence.begin();
    }

    public void releaseHandshake(AuthRegistrationFence.Ticket ticket) {
        fence.release(ticket);
    }

    private final Map<String, Socket> sockets = new ConcurrentHashMap<>();
    private final SendLimits sendLimits;
    private final CloseThreads closeThreads;
    private final RealtimeSendOverflow realtimeSendOverflow;
    private final List<AuthCleanupObserver> authCleanupObservers;

    /**
     * Platform threads, not virtual: a close blocked on a stalled client may hold a monitor in the container's
     * WebSocket code and would pin (and with enough of them starve) the virtual-thread carriers.
     */
    public static ExecutorService newCloseExecutor() {
        AtomicInteger counter = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                CLOSE_THREADS, CLOSE_THREADS, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
                    Thread thread = new Thread(runnable, "realtime-close-" + counter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    /**
     * Tracks a newly opened socket and returns the decorated session that every send and close must use. The
     * handler's callbacks keep receiving the raw session; {@link #send} looks the decorated one up by id.
     */
    public WebSocketSession register(WebSocketSession session) {
        boundBlockingSends(session);
        CloseTracking tracked = new CloseTracking(session);
        Socket socket = new Socket(
                session,
                tracked,
                new ConcurrentWebSocketSessionDecorator(
                        tracked,
                        sendLimits.timeMillis(),
                        sendLimits.bufferBytes(),
                        ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE));
        sockets.put(session.getId(), socket);
        return socket.decorated;
    }

    public boolean registerAuthenticated(WebSocketSession session, java.time.Clock clock) {
        Object raw = session.getAttributes().get(AUTH_TICKET);
        String user = RealtimeSessionAttributes.userId(session), family = RealtimeSessionAttributes.familyId(session);
        var deadline = RealtimeSessionAttributes.expiresAt(session);
        if (!(raw instanceof AuthRegistrationFence.Ticket ticket)
                || user == null
                || family == null
                || deadline == null) {
            if (raw instanceof AuthRegistrationFence.Ticket captured) fence.release(captured);
            rejectUnregistered(session);
            return false;
        }
        var expiry = new AuthSocketExpiry(
                clock, deadline, () -> close(session, AuthSocketExpiry.AUTH_EXPIRED), (delay, task) -> {
                    var future = authTimers.schedule(task, Math.max(0, delay.toMillis()), TimeUnit.MILLISECONDS);
                    return () -> future.cancel(false);
                });
        boolean registered = fence.register(
                ticket,
                user,
                family,
                () -> {
                    expiries.put(session.getId(), expiry);
                    register(session);
                },
                () -> {
                    if (sockets.containsKey(session.getId())) close(session);
                    else rejectUnregistered(session);
                });
        if (!registered) {
            expiry.close();
            return false;
        }
        expiry.arm();
        return expiry.beforeFrame();
    }

    private void rejectUnregistered(WebSocketSession session) {
        try {
            closeThreads.executor().execute(() -> {
                try {
                    session.close(UNAUTHENTICATED);
                } catch (IOException ignored) {
                }
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    public boolean beforeFrame(WebSocketSession session) {
        var expiry = expiries.get(session.getId());
        return expiry != null && expiry.beforeFrame();
    }

    /**
     * Caps every container write on this socket at the send time limit (R19). Only Tomcat's native session has the
     * property; other sessions (tests, another container) keep their own timeout.
     */
    private void boundBlockingSends(WebSocketSession session) {
        if (session instanceof NativeWebSocketSession nativeSession) {
            jakarta.websocket.Session container = nativeSession.getNativeSession(jakarta.websocket.Session.class);
            if (container != null) {
                container.getUserProperties().put(TOMCAT_BLOCKING_SEND_TIMEOUT, (long) sendLimits.timeMillis());
            }
        }
    }

    /** Login revocation is intentional even when the peer fails the close handshake. */
    public boolean leavingRequested(WebSocketSession session) {
        Socket socket = sockets.get(session.getId());
        return socket != null && socket.leaving;
    }

    /** Server-owned cause, recorded before scheduling a close; never derived from peer close text. */
    public CloseCause closeCause(WebSocketSession session) {
        Socket socket = sockets.get(session.getId());
        return socket == null ? CloseCause.UNSPECIFIED : socket.closeCause;
    }

    public enum CloseCause {
        UNSPECIFIED,
        SUBJECT_REMOVED
    }

    public void remove(WebSocketSession session) {
        sockets.remove(session.getId());
        var expiry = expiries.remove(session.getId());
        if (expiry != null) expiry.close();
        if (session.getAttributes().get(AUTH_TICKET) instanceof AuthRegistrationFence.Ticket ticket)
            fence.release(ticket);
    }

    /** The open sockets (decorated), for periodic checks. */
    public List<WebSocketSession> open() {
        return sockets.values().stream()
                .map(s -> (WebSocketSession) s.decorated)
                .toList();
    }

    /** The registered decorated session for a transport connection ID, or null after removal. */
    public @Nullable WebSocketSession session(String connection) {
        Socket socket = sockets.get(connection);
        return socket == null ? null : socket.decorated;
    }

    /** Number of open sockets of {@code userId}. */
    public long count(String userId) {
        return sockets.values().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s.raw)))
                .count();
    }

    /**
     * Sends {@code message} to the socket. Never throws, and never waits for another sender's write: if a write is in
     * progress the message is queued and this returns at once. If the socket is idle, <b>this caller performs the
     * write and blocks until it completes, at most {@link RealtimeProperties#sendTimeLimit()}</b> (the container
     * timeout set in {@link #register}) — so do not call it from the world actor or tick thread. A socket that is
     * gone, closing or failing drops the message (the client recovers through {@code seq} gaps and snapshots); one
     * over its limits goes to {@link RealtimeSendOverflow} once, and is dropped from then on (overflow is terminal).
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
            realtimeSendOverflow.onSendOverflow(socket.decorated, this);
        } catch (IOException | IllegalStateException e) {
            // The connection is broken or closing; its afterConnectionClosed removes it.
            log.debug("Could not send to realtime session {}", session.getId(), e);
        }
    }

    public void closeUser(String userId) {
        closeUser(userId, CloseCause.UNSPECIFIED);
    }

    public void closeUser(String userId, CloseCause cause) {
        fence.closeUser(userId);
        var targets = sockets.values().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s.raw)))
                .toList();
        // A later ordinary revocation must not erase an already-recorded removal cause.
        if (cause == CloseCause.SUBJECT_REMOVED) targets.forEach(socket -> socket.closeCause = cause);
        close(targets);
    }

    public void closeFamily(String httpSessionId) {
        fence.closeFamily(httpSessionId);
        close(sockets.values().stream()
                .filter(s -> Objects.equals(httpSessionId, RealtimeSessionAttributes.familyId(s.raw)))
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
        if (status.getCode() == UNAUTHENTICATED.getCode()) {
            socket.leaving = true;
        }
        try {
            closeThreads.executor().execute(() -> closeNow(socket, status));
        } catch (RejectedExecutionException e) {
            log.warn("Could not schedule closing realtime session {} (shutting down)", socket.raw.getId());
        }
    }

    private void closeNow(Socket socket, CloseStatus status) {
        try {
            if (socket.closeFailed) {
                // The decorator ignores every close after its first one, even a failed one: retry on the raw session.
                socket.raw.close(status);
                authCleanupObservers.forEach(observer -> observer.onRetry(AuthCleanupObserver.Result.OK));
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
            int failures = socket.closeFailures.incrementAndGet();
            var result = failures >= 3 ? AuthCleanupObserver.Result.EXHAUSTED : AuthCleanupObserver.Result.FAILED;
            authCleanupObservers.forEach(observer -> observer.onRetry(result));
            if (failures < 3) {
                try {
                    authTimers.schedule(() -> close(socket, status), failures, TimeUnit.SECONDS);
                } catch (RejectedExecutionException ignored) {
                }
            }
            log.warn("Could not close realtime session {}", socket.raw.getId(), e);
        }
    }

    @Override
    public void destroy() {
        authTimers.shutdownNow();
        expiries.values().forEach(AuthSocketExpiry::close);
        if (closeThreads.executor() instanceof ExecutorService ownedCloser) {
            // A close stuck on a stalled client must not hold up shutdown.
            ownedCloser.shutdownNow();
        }
    }

    private static final class Socket {
        final WebSocketSession raw;
        final CloseTracking tracked;
        final ConcurrentWebSocketSessionDecorator decorated;
        volatile boolean closeFailed;
        final AtomicInteger closeFailures = new AtomicInteger();
        volatile boolean leaving;
        volatile CloseCause closeCause = CloseCause.UNSPECIFIED;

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

    public record CloseThreads(Executor executor) {}

    public record SendLimits(int timeMillis, int bufferBytes) {
        public static SendLimits from(RealtimeProperties properties) {
            return new SendLimits(
                    Math.toIntExact(properties.sendTimeLimit().toMillis()),
                    Math.toIntExact(properties.sendBufferSizeLimit().toBytes()));
        }
    }
}
