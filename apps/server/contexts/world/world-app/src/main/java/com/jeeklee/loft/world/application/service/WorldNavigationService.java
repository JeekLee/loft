package com.jeeklee.loft.world.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.OwnStudios;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
@org.springframework.stereotype.Service
public class WorldNavigationService {
    private static final System.Logger LOG = System.getLogger(WorldNavigationService.class.getName());

    static final int CHECKERS = 2;
    static final int WAITING = 32;

    private final StudioPasswords studioPasswords;
    private final com.jeeklee.loft.world.application.port.StudioEntryExecutor studioEntryExecutor;
    private final com.jeeklee.loft.world.application.port.VisitTargets visitTargets;
    private final OwnStudios ownStudios;
    private final com.jeeklee.loft.world.application.port.WorldExecution worldExecution;
    private final com.jeeklee.loft.world.application.port.WorldClientDelivery worldClientDelivery;
    private final Set<ConnectionId> checking = ConcurrentHashMap.newKeySet();

    /**
     * Sends {@code EnterStudio} for {@code request} through {@code send} (now, or after the password check), or calls
     * {@code busy} when the check cannot be taken now.
     */
    public void enter(
            ParticipantId user,
            ConnectionId connection,
            String studioId,
            String password,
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
                            user, connection, studioId, studioPasswords.check(studioId, user, password));
                },
                send,
                busy);
    }

    /** Social authorization and admission share the door-entry executor and per-socket busy state (M16 R9). */
    public void visit(
            ParticipantId user,
            ConnectionId connection,
            String friendId,
            String password,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        submit(
                connection,
                () -> {},
                () -> {
                    String friend;
                    try {
                        friend = java.util.UUID.fromString(friendId).toString();
                    } catch (IllegalArgumentException e) {
                        refused.accept(CommonErrorCode.INVALID_REQUEST);
                        return null;
                    }
                    var result = visitTargets.friend(user.value(), friend);
                    if (result.refusal() != null) {
                        refused.accept(result.refusal());
                        return null;
                    }
                    String studio = java.util.Objects.requireNonNull(result.studioId());
                    return new WorldCommand.VisitStudio(
                            user, connection, studio, studioPasswords.check(studio, user, password));
                },
                send,
                busy);
    }

    /** Own visits use the same bounded admission checks; the client cannot name a target. */
    public void visitOwn(
            ParticipantId user,
            ConnectionId connection,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        submit(
                connection,
                () -> {},
                () -> {
                    var studio = ownStudios.allocatedTo(user);
                    if (studio.isEmpty()) {
                        refused.accept(StudioEntryError.UNKNOWN_STUDIO);
                        return null;
                    }
                    String id = studio.orElseThrow();
                    return new WorldCommand.VisitStudio(user, connection, id, studioPasswords.check(id, user, ""));
                },
                send,
                busy);
    }

    /** Gathering resolution and the ordinary admission check run on the same bounded executor as visits. */
    public void visitGathering(
            ParticipantId user,
            ConnectionId connection,
            String id,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        submit(
                connection,
                () -> {},
                () -> {
                    var target = visitTargets.gathering(id);
                    if (target.refusal() != null) {
                        refused.accept(target.refusal());
                        return null;
                    }
                    String studio = java.util.Objects.requireNonNull(target.studioId());
                    return new WorldCommand.VisitStudio(
                            user, connection, studio, studioPasswords.check(studio, user, ""));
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
            studioEntryExecutor.execute(() -> {
                boolean handed = false;
                try {
                    WorldCommand command;
                    try {
                        command = check.run();
                    } catch (RuntimeException e) {
                        // Do not include the exception: an external admission implementation may echo its input.
                        LOG.log(
                                System.Logger.Level.WARNING,
                                "Studio admission check failed for connection " + connection);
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
    public void forget(ConnectionId connection) {
        checking.remove(connection);
    }

    public void enterFromSocket(String user, String connection, String studio, String password) {
        enter(
                new ParticipantId(user),
                new ConnectionId(connection),
                studio,
                password,
                command -> send(connection, command),
                () -> busy(connection));
    }

    public void visitFromSocket(String user, String connection, String friend, String password) {
        visit(
                new ParticipantId(user),
                new ConnectionId(connection),
                friend,
                password,
                command -> send(connection, command),
                error -> worldClientDelivery.error(connection, error),
                () -> busy(connection));
    }

    public void visitOwnFromSocket(String user, String connection) {
        visitOwn(
                new ParticipantId(user),
                new ConnectionId(connection),
                command -> send(connection, command),
                error -> worldClientDelivery.error(connection, error),
                () -> busy(connection));
    }

    public void visitGatheringFromSocket(String user, String connection, String id) {
        visitGathering(
                new ParticipantId(user),
                new ConnectionId(connection),
                id,
                command -> send(connection, command),
                error -> worldClientDelivery.error(connection, error),
                () -> busy(connection));
    }

    public void forgetSocket(String connection) {
        forget(new ConnectionId(connection));
    }

    private void send(String connection, WorldCommand command) {
        if (!worldExecution.offer(command))
            worldClientDelivery.close(
                    connection, com.jeeklee.loft.world.application.port.WorldClientDelivery.Closure.OVERLOADED);
    }

    private void busy(String connection) {
        worldClientDelivery.error(connection, com.jeeklee.loft.world.domain.exception.WorldErrorCode.RATE_LIMITED);
    }
}
