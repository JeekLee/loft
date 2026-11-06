package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.EnterStudio;
import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * {@code EnterStudio} on its way to the actor (M4 S5, M12 R14). Every attempt first confirms on the actor that the
 * sender is outside a room, then checks admission off the actor and off the socket thread, on a small bounded
 * pool ({@value #CHECKERS} threads, {@value #WAITING} waiting), and only the result enters the actor as the grant; the
 * actor still compares it with the studio's current lock version. One check per socket at a time: a second request
 * while the first is checked, or a full pool, is refused ({@code busy}, the caller answers {@code WLD-004}). The frame
 * itself was already counted against the socket's inbound budget (R34). The socket counts as checking until its
 * command is handed on, so the replies to two quick attempts keep their order. The password is never logged.
 */
@Slf4j
final class StudioEntryRequests {

    static final int CHECKERS = 2;
    static final int WAITING = 32;

    private final StudioPasswords passwords;
    private final Executor checks;
    private final @Nullable ExecutorService ownPool;
    private final Set<ConnectionId> checking = ConcurrentHashMap.newKeySet();

    /** With its own bounded pool, shut down by {@link #close} (the gateway's shutdown, S5 M2). */
    StudioEntryRequests(StudioPasswords passwords) {
        this(passwords, pool(), true);
    }

    StudioEntryRequests(StudioPasswords passwords, Executor checks) {
        this(passwords, checks, false);
    }

    private StudioEntryRequests(StudioPasswords passwords, Executor checks, boolean owned) {
        this.passwords = passwords;
        this.checks = checks;
        this.ownPool = owned && checks instanceof ExecutorService service ? service : null;
    }

    /**
     * Sends {@code EnterStudio} for {@code request} through {@code send} (now, or after the password check), or calls
     * {@code busy} when the check cannot be taken now.
     */
    void enter(
            ParticipantId user,
            ConnectionId connection,
            EnterStudio request,
            Consumer<WorldCommand> send,
            Runnable busy) {
        String studioId = request.getStudioId();
        String password = request.getPassword();
        synchronized (checking) {
            if (!checking.add(connection)) {
                busy.run();
                return;
            }
        }
        // Queue the preflight at receipt time, not when a backlogged checker eventually starts.
        var ready = new CompletableFuture<Boolean>();
        try {
            send.accept(new WorldCommand.PrepareStudioEntry(user, connection, ready));
            checks.execute(() -> {
                boolean handed = false;
                try {
                    // A request issued inside must not become a fresh entry after a concurrent kick moves its
                    // sender to the door. Preflight runs on the actor; only this worker waits or performs I/O.
                    try {
                        if (!ready.get(5, TimeUnit.SECONDS)) return;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        busy.run();
                        return;
                    } catch (ExecutionException | TimeoutException e) {
                        busy.run();
                        return;
                    }
                    EntryGrant grant;
                    try {
                        grant = passwords.check(studioId, user, password);
                    } catch (RuntimeException e) {
                        // A locked door stays shut (STU-002); the client may try again.
                        log.warn("Studio password check failed for connection {}", connection, e);
                        busy.run();
                        return;
                    }
                    synchronized (checking) {
                        try {
                            send.accept(new WorldCommand.EnterStudio(user, connection, studioId, grant));
                        } finally {
                            checking.remove(connection);
                            handed = true;
                        }
                    }
                } finally {
                    // Enqueue and release atomically with respect to the next socket attempt. An eager actor can
                    // reply immediately; that reply's next attempt must neither overtake nor see a stale busy flag.
                    if (!handed)
                        synchronized (checking) {
                            checking.remove(connection);
                        }
                }
            });
        } catch (RejectedExecutionException e) {
            checking.remove(connection);
            busy.run();
        }
    }

    /** The socket closed. */
    void forget(ConnectionId connection) {
        checking.remove(connection);
    }

    /** Stops the own pool (checks in flight are interrupted; their sockets are closing anyway). Later entries: busy. */
    void close() {
        if (ownPool != null) {
            ownPool.shutdownNow();
        }
    }

    private static ExecutorService pool() {
        AtomicInteger counter = new AtomicInteger();
        return new ThreadPoolExecutor(
                CHECKERS,
                CHECKERS,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(WAITING),
                runnable -> {
                    Thread thread = new Thread(runnable, "studio-password-" + counter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }
}
