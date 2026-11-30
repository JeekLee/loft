package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSendOverflow;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;

class RealtimeConnectionsTest {

    private static final UserId ALICE = new UserId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    private static final UserId BOB = new UserId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c");

    private final RealtimeConnections connections = RealtimeTestConnections.inline();

    @Test
    void closesEverySocketOfAUserWithTheUnauthenticatedCode() throws Exception {
        WebSocketSession tab1 = socket("s1", ALICE, "http-a");
        WebSocketSession tab2 = socket("s2", ALICE, "http-b");
        WebSocketSession other = socket("s3", BOB, "http-c");
        connections.register(tab1);
        connections.register(tab2);
        connections.register(other);

        connections.closeUser(ALICE.value());

        verify(tab1).close(RealtimeConnections.UNAUTHENTICATED);
        verify(tab2).close(RealtimeConnections.UNAUTHENTICATED);
        verify(other, never()).close(any());
    }

    @Test
    void closesOnlyTheSocketsOpenedWithThatHttpSession() throws Exception {
        WebSocketSession sameSession1 = socket("s1", ALICE, "http-a");
        WebSocketSession sameSession2 = socket("s2", ALICE, "http-a");
        WebSocketSession otherSession = socket("s3", ALICE, "http-b");
        connections.register(sameSession1);
        connections.register(sameSession2);
        connections.register(otherSession);

        connections.closeFamily("http-a");

        verify(sameSession1).close(RealtimeConnections.UNAUTHENTICATED);
        verify(sameSession2).close(RealtimeConnections.UNAUTHENTICATED);
        verify(otherSession, never()).close(any());
    }

    @Test
    void removedSocketsAreNotClosedAgain() throws Exception {
        WebSocketSession tab = socket("s1", ALICE, "http-a");
        connections.register(tab);

        connections.remove(tab);
        connections.closeUser(ALICE.value());
        connections.closeFamily("http-a");

        verify(tab, never()).close(any());
        assertThat(connections.count(ALICE.value())).isZero();
    }

    @Test
    void oneFailingCloseDoesNotStopTheOthers() throws Exception {
        WebSocketSession broken = socket("s1", ALICE, "http-a");
        WebSocketSession tab = socket("s2", ALICE, "http-a");
        doThrow(new IOException("gone")).when(broken).close(any(CloseStatus.class));
        connections.register(broken);
        connections.register(tab);

        connections.closeUser(ALICE.value());

        verify(tab).close(RealtimeConnections.UNAUTHENTICATED);
    }

    /** Review U5 M1: a failed close keeps the socket tracked, so a later revocation reaches it again. */
    @Test
    void socketWhoseCloseFailedStaysTrackedAndIsRetried() throws Exception {
        WebSocketSession broken = socket("s1", ALICE, "http-a");
        doThrow(new IOException("busy")).when(broken).close(any(CloseStatus.class));
        connections.register(broken);

        connections.closeUser(ALICE.value());

        assertThat(connections.count(ALICE.value())).isEqualTo(1);
        connections.closeFamily("http-a");
        verify(broken, times(2)).close(RealtimeConnections.UNAUTHENTICATED);
    }

    @Test
    void closedSocketLeavesTheRegistryOnlyWhenRemoved() throws Exception {
        WebSocketSession tab = socket("s1", ALICE, "http-a");
        connections.register(tab);

        connections.closeUser(ALICE.value());
        assertThat(connections.count(ALICE.value())).isEqualTo(1);

        connections.remove(tab);
        assertThat(connections.count(ALICE.value())).isZero();
    }

    @Test
    void unboundSocketIsNotCountedForAnyUser() {
        WebSocketSession unbound = socket("s1", null, null);

        connections.register(unbound);

        assertThat(connections.count(ALICE.value())).isZero();
    }

    @Test
    void unauthenticatedCloseCodeIs4401() {
        assertThat(RealtimeConnections.UNAUTHENTICATED.getCode()).isEqualTo(4401);
        assertThat(RealtimeConnections.UNAUTHENTICATED.getReason()).isEqualTo("unauthenticated");
    }

    // --- M1 review m5: serialized sends, closes off the caller's thread, send limits ---

    /** A stalled client holds its close (the close frame cannot be written); the logout must not wait for it. */
    @Test
    void revocationReturnsWhileTheCloseIsStalled() throws Exception {
        ExecutorService closer = Executors.newCachedThreadPool();
        RealtimeConnections async = new RealtimeConnections(
                RealtimeConnections.SendLimits.from(RealtimeProperties.defaults()),
                new RealtimeConnections.CloseThreads(closer),
                RealtimeSendOverflow.CLOSE,
                java.util.List.of());
        WebSocketSession stalled = socket("s1", ALICE, "http-a");
        CountDownLatch closeEntered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
                    closeEntered.countDown();
                    release.await();
                    return null;
                })
                .when(stalled)
                .close(any(CloseStatus.class));
        async.register(stalled);
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(1), () -> async.closeFamily("http-a"));
            assertTimeoutPreemptively(Duration.ofSeconds(1), () -> async.closeUser(ALICE.value()));

            assertThat(async.leavingRequested(stalled)).isTrue();
            assertThat(closeEntered.await(5, TimeUnit.SECONDS)).isTrue();
            verify(stalled).close(RealtimeConnections.UNAUTHENTICATED);
        } finally {
            release.countDown();
            async.destroy();
            closer.shutdownNow();
        }
    }

    @Test
    void sendGoesThroughTheRegisteredSocket() throws Exception {
        WebSocketSession tab = socket("s1", ALICE, "http-a");
        connections.register(tab);

        connections.send(tab, ServerMessage.newBuilder().setSeq(7).build());

        verify(tab).sendMessage(any(BinaryMessage.class));
    }

    @Test
    void sendToASocketThatIsNotOpenIsDropped() throws Exception {
        WebSocketSession gone = socket("s1", ALICE, "http-a");

        connections.send(gone, ServerMessage.getDefaultInstance());

        verify(gone, never()).sendMessage(any());
    }

    /**
     * The container's socket fails a send that overlaps another one, or comes after the close, with
     * IllegalStateException (Tomcat: "remote endpoint was in state [BINARY_FULL_WRITING]"). Pongs from the handler
     * thread and broadcasts from the actor race; with a close in the middle. No send may overlap another and nothing
     * may reach the callers.
     */
    @Test
    void concurrentSendsAndACloseNeitherOverlapNorThrow() throws Exception {
        ExecutorService closer = Executors.newCachedThreadPool();
        RealtimeConnections async = new RealtimeConnections(
                RealtimeConnections.SendLimits.from(RealtimeProperties.defaults()),
                new RealtimeConnections.CloseThreads(closer),
                RealtimeSendOverflow.CLOSE,
                java.util.List.of());
        UnsafeSocket unsafe = new UnsafeSocket();
        WebSocketSession tab = socket("s1", ALICE, "http-a");
        doAnswer(invocation -> {
                    unsafe.send();
                    return null;
                })
                .when(tab)
                .sendMessage(any());
        doAnswer(invocation -> {
                    unsafe.close();
                    return null;
                })
                .when(tab)
                .close(any(CloseStatus.class));
        async.register(tab);

        int senders = 8;
        ExecutorService pool = Executors.newFixedThreadPool(senders + 1);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < senders; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int n = 0; n < 200; n++) {
                        async.send(tab, ServerMessage.newBuilder().setSeq(n).build());
                    }
                    return null;
                }));
            }
            futures.add(pool.submit(() -> {
                start.await();
                // Close in the middle of the sending, not before it starts.
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (unsafe.sends.get() < 20 && System.nanoTime() < deadline) {
                    Thread.onSpinWait();
                }
                async.closeUser(ALICE.value());
                return null;
            }));
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
            closer.shutdown();
            assertThat(closer.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
            closer.shutdownNow();
        }

        // The real assertion: send swallows IllegalStateException by design, so callers never see one.
        assertThat(unsafe.overlaps.get()).as("overlapping sends").isZero();
        assertThat(unsafe.sends.get()).isPositive();
        assertThat(unsafe.closes.get()).isEqualTo(1);
    }

    /**
     * A send blocked past the time limit, with more queued behind it than the buffer allows: the next sender gets
     * through at once, the overflow handler runs once, and the socket gets nothing more.
     */
    @Test
    void aStalledSocketOverflowsOnceAndDoesNotBlockOtherSenders() throws Exception {
        RealtimeProperties tight = new RealtimeProperties(
                Duration.ofMillis(50),
                DataSize.ofBytes(64),
                RealtimeProperties.defaults().sessionCheckInterval(),
                60,
                30,
                Duration.ofSeconds(3));
        List<WebSocketSession> overflowed = new CopyOnWriteArrayList<>();
        RealtimeConnections limited = new RealtimeConnections(
                RealtimeConnections.SendLimits.from(tight),
                new RealtimeConnections.CloseThreads(Runnable::run),
                (s, c) -> overflowed.add(s),
                java.util.List.of());
        WebSocketSession stalled = socket("s1", ALICE, "http-a");
        CountDownLatch sendEntered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
                    sendEntered.countDown();
                    release.await();
                    return null;
                })
                .when(stalled)
                .sendMessage(any());
        WebSocketSession socket = limited.register(stalled);
        ServerMessage big = ServerMessage.newBuilder()
                .setError(com.jeeklee.loft.protocol.v1.Error.newBuilder().setCode("X".repeat(100)))
                .build();
        Thread blocked = new Thread(() -> limited.send(stalled, big));
        blocked.start();
        try {
            assertThat(sendEntered.await(5, TimeUnit.SECONDS)).isTrue();

            assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
                for (int i = 0; i < 10; i++) {
                    limited.send(stalled, big);
                }
            });

            assertThat(overflowed).containsExactly(socket);
        } finally {
            release.countDown();
            blocked.join(5_000);
        }
        verify(stalled, times(1)).sendMessage(any());
    }

    /**
     * R19: the decorator does not bound the caller that performs the write — it blocks for the whole write while
     * others queue and return. The bound is the container's blocking-send timeout, set per socket below.
     */
    @Test
    void theWritingCallerBlocksForTheStalledWriteWhileOthersReturn() throws Exception {
        WebSocketSession stalled = socket("s1", ALICE, "http-a");
        CountDownLatch writeEntered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
                    writeEntered.countDown();
                    release.await();
                    return null;
                })
                .when(stalled)
                .sendMessage(any());
        connections.register(stalled);
        CountDownLatch writerReturned = new CountDownLatch(1);
        Thread writer = new Thread(() -> {
            connections.send(stalled, ServerMessage.newBuilder().setSeq(1).build());
            writerReturned.countDown();
        });
        writer.start();
        try {
            assertThat(writeEntered.await(5, TimeUnit.SECONDS)).isTrue();

            assertTimeoutPreemptively(
                    Duration.ofSeconds(1),
                    () -> connections.send(
                            stalled, ServerMessage.newBuilder().setSeq(2).build()));

            assertThat(writerReturned.getCount())
                    .as("the writing caller is still blocked")
                    .isEqualTo(1);
            assertThat(writer.getState()).isEqualTo(Thread.State.WAITING);
        } finally {
            release.countDown();
        }
        assertThat(writerReturned.await(5, TimeUnit.SECONDS)).isTrue();
        writer.join(5_000);
    }

    /** R19: every container write on the socket (data and close frame) is capped at the send time limit. */
    @Test
    void registerCapsTheContainerBlockingSendTimeoutAtTheSendTimeLimit() {
        WebSocketSession tomcatBacked =
                mock(WebSocketSession.class, withSettings().extraInterfaces(NativeWebSocketSession.class));
        jakarta.websocket.Session container = mock(jakarta.websocket.Session.class);
        Map<String, Object> userProperties = new HashMap<>();
        when(container.getUserProperties()).thenReturn(userProperties);
        when(((NativeWebSocketSession) tomcatBacked).getNativeSession(jakarta.websocket.Session.class))
                .thenReturn(container);
        when(tomcatBacked.getId()).thenReturn("s1");

        connections.register(tomcatBacked);

        assertThat(userProperties)
                .containsEntry(
                        RealtimeConnections.TOMCAT_BLOCKING_SEND_TIMEOUT,
                        RealtimeProperties.defaults().sendTimeLimit().toMillis());
    }

    @Test
    void defaultOverflowClosesTheSocketAsNotReliable() throws Exception {
        WebSocketSession slow = socket("s1", ALICE, "http-a");
        WebSocketSession socket = connections.register(slow);

        RealtimeSendOverflow.CLOSE.onSendOverflow(socket, connections);

        verify(slow).close(CloseStatus.SESSION_NOT_RELIABLE);
    }

    /** Mimics the container: concurrent sends and sends after close throw IllegalStateException. */
    private static final class UnsafeSocket {
        final AtomicInteger inFlight = new AtomicInteger();
        final AtomicInteger overlaps = new AtomicInteger();
        final AtomicInteger sends = new AtomicInteger();
        final AtomicInteger closes = new AtomicInteger();
        final AtomicInteger closesDuringSend = new AtomicInteger();
        volatile boolean closed;

        void send() {
            if (closed) {
                throw new IllegalStateException("The WebSocket session has been closed");
            }
            if (inFlight.incrementAndGet() > 1) {
                overlaps.incrementAndGet();
                inFlight.decrementAndGet();
                throw new IllegalStateException("The remote endpoint was in state [BINARY_FULL_WRITING]");
            }
            try {
                sends.incrementAndGet();
                LockSupport.parkNanos(20_000); // a write takes time: long enough for racing senders to overlap
            } finally {
                inFlight.decrementAndGet();
            }
        }

        /**
         * Records a close that lands during a write but does not fail it: neither the decorator's close nor the
         * fallback takes the flush lock, so a close may overlap a write. That is safe only because the container
         * serializes the close frame behind the write in progress (Tomcat waits for it); this code relies on that.
         */
        void close() {
            if (inFlight.get() > 0) {
                closesDuringSend.incrementAndGet();
            }
            closes.incrementAndGet();
            closed = true;
        }
    }

    private static WebSocketSession socket(String id, @Nullable UserId user, @Nullable String httpSessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        if (user != null) {
            attributes.put(RealtimeSessionAttributes.USER_ID, user.value());
        }
        if (httpSessionId != null) {
            attributes.put(RealtimeSessionAttributes.FAMILY_ID, httpSessionId);
        }
        when(session.getId()).thenReturn(id);
        when(session.getAttributes()).thenReturn(attributes);
        when(session.isOpen()).thenReturn(true);
        return session;
    }
}
