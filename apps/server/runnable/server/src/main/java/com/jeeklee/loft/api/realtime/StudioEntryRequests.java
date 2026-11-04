package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.EnterStudio;
import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code EnterStudio} on its way to the actor (M4 S5, Ruling R4). Without a password it goes on at once with {@link
 * EntryGrant#NONE}. With one, the password is checked off the actor and off the socket thread, on a small bounded
 * pool ({@value #CHECKERS} threads, {@value #WAITING} waiting), and only the result enters the actor as the grant; the
 * actor still compares it with the studio's current lock version. One check per socket at a time: a second request
 * while the first is checked, or a full pool, is refused ({@code busy}, the caller answers {@code WLD-004}). The frame
 * itself was already counted against the socket's inbound budget (R34). The password is never logged.
 */
@Slf4j
final class StudioEntryRequests {

    static final int CHECKERS = 2;
    static final int WAITING = 32;

    private final StudioPasswords passwords;
    private final Executor checks;
    private final Set<ConnectionId> checking = ConcurrentHashMap.newKeySet();

    StudioEntryRequests(StudioPasswords passwords) {
        this(passwords, pool());
    }

    StudioEntryRequests(StudioPasswords passwords, Executor checks) {
        this.passwords = passwords;
        this.checks = checks;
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
        if (password.isEmpty()) {
            send.accept(new WorldCommand.EnterStudio(user, connection, studioId, EntryGrant.NONE));
            return;
        }
        if (!checking.add(connection)) {
            busy.run();
            return;
        }
        try {
            checks.execute(() -> {
                EntryGrant grant;
                try {
                    grant = passwords.check(studioId, user, password);
                } catch (RuntimeException e) {
                    // A locked door stays shut (STU-002); the client may try again.
                    log.warn("Studio password check failed for connection {}", connection, e);
                    grant = EntryGrant.NONE;
                } finally {
                    checking.remove(connection);
                }
                send.accept(new WorldCommand.EnterStudio(user, connection, studioId, grant));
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

    private static Executor pool() {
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
