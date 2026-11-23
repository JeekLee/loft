package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.EnterStudio;
import com.jeeklee.loft.protocol.v1.VisitFriendStudio;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.OwnStudios;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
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
 * sender is outside a room (visits skip that preflight), then checks admission off the actor and off the socket thread, on a small bounded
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
        // Door preflight is enqueued at receipt time; a queued check must not turn an in-room entry into a visit.
        var ready = new CompletableFuture<Boolean>();
        submit(
                connection,
                () -> send.accept(new WorldCommand.PrepareStudioEntry(user, connection, ready)),
                () -> {
                    try {
                        if (!ready.get(5, TimeUnit.SECONDS)) return null;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        busy.run();
                        return null;
                    } catch (ExecutionException | TimeoutException e) {
                        busy.run();
                        return null;
                    }
                    return new WorldCommand.EnterStudio(
                            user,
                            connection,
                            request.getStudioId(),
                            passwords.check(request.getStudioId(), user, request.getPassword()));
                },
                send,
                busy);
    }

    /** Social authorization and admission share the door-entry executor and per-socket busy state (M16 R9). */
    void visit(
            ParticipantId user,
            ConnectionId connection,
            VisitFriendStudio request,
            FriendVisits visits,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        submit(
                connection,
                () -> {},
                () -> {
                    UserId friend;
                    try {
                        friend = UserId.of(request.getFriendUserId());
                    } catch (IllegalArgumentException e) {
                        refused.accept(CommonErrorCode.INVALID_REQUEST);
                        return null;
                    }
                    var result = visits.studioToVisit(UserId.of(user.value()), friend);
                    if (result instanceof FriendVisits.Refused refusal) {
                        refused.accept(refusal.reason().errorCode());
                        return null;
                    }
                    String studio = ((FriendVisits.Studio) result).studioId();
                    return new WorldCommand.VisitStudio(
                            user, connection, studio, passwords.check(studio, user, request.getPassword()));
                },
                send,
                busy);
    }

    /** Own visits use the same bounded admission checks; the client cannot name a target. */
    void visitOwn(
            ParticipantId user,
            ConnectionId connection,
            OwnStudios studios,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        submit(
                connection,
                () -> {},
                () -> {
                    var studio = studios.allocatedTo(user);
                    if (studio.isEmpty()) {
                        refused.accept(StudioEntryError.UNKNOWN_STUDIO);
                        return null;
                    }
                    String id = studio.orElseThrow();
                    return new WorldCommand.VisitStudio(user, connection, id, passwords.check(id, user, ""));
                },
                send,
                busy);
    }

    /** Gathering resolution and the ordinary admission check run on the same bounded executor as visits. */
    void visitGathering(
            ParticipantId user,
            ConnectionId connection,
            String id,
            com.jeeklee.loft.gathering.application.service.GatheringService gatherings,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        submit(
                connection,
                () -> {},
                () -> {
                    var target = gatherings.studioToVisit(id);
                    if (target.isEmpty()) {
                        refused.accept(com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode.NOT_VISITABLE);
                        return null;
                    }
                    String studio = target.orElseThrow();
                    return new WorldCommand.VisitStudio(user, connection, studio, passwords.check(studio, user, ""));
                },
                send,
                busy);
    }

    @FunctionalInterface
    private interface Check {
        @Nullable
        WorldCommand run();
    }

    private void submit(
            ConnectionId connection, Runnable prepare, Check check, Consumer<WorldCommand> send, Runnable busy) {
        synchronized (checking) {
            if (!checking.add(connection)) {
                busy.run();
                return;
            }
        }
        try {
            prepare.run();
            checks.execute(() -> {
                boolean handed = false;
                try {
                    WorldCommand command;
                    try {
                        command = check.run();
                    } catch (RuntimeException e) {
                        // Do not include the exception: an external admission implementation may echo its input.
                        log.warn("Studio admission check failed for connection {}", connection);
                        busy.run();
                        return;
                    }
                    if (command == null) return;
                    synchronized (checking) {
                        try {
                            send.accept(command);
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
