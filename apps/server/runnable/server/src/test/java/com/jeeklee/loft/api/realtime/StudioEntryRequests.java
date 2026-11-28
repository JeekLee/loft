package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

class StudioEntryRequests {
    private final StudioPasswords passwords;
    private final java.util.concurrent.Executor executor;
    private final @org.jspecify.annotations.Nullable ExecutorService owner;
    private FriendVisits visits = (user, friend) -> new FriendVisits.Refused(FriendVisits.Refusal.NO_STUDIO);
    private OwnStudios own = user -> java.util.Optional.empty();
    private com.jeeklee.loft.studio.application.service.StudioEventService gatherings =
            org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.service.StudioEventService.class);
    private final com.jeeklee.loft.world.application.service.WorldNavigationService delegate;

    StudioEntryRequests(
            StudioPasswords passwords,
            java.util.concurrent.Executor executor,
            @org.jspecify.annotations.Nullable ExecutorService owner) {
        this.passwords = passwords;
        this.executor = executor;
        this.owner = owner;
        delegate = service(
                org.mockito.Mockito.mock(WorldExecution.class), org.mockito.Mockito.mock(WorldClientDelivery.class));
    }

    private VisitTargets targets() {
        return new VisitTargets() {
            public Target friend(String user, String friend) {
                var target = visits.studioToVisit(
                        com.jeeklee.loft.social.domain.model.common.UserId.of(user),
                        com.jeeklee.loft.social.domain.model.common.UserId.of(friend));
                return target instanceof FriendVisits.Studio studio
                        ? new Target(studio.studioId(), null)
                        : new Target(
                                null, ((FriendVisits.Refused) target).reason().errorCode());
            }

            public Target gathering(String id) {
                return gatherings
                        .studioToVisit(id)
                        .map(studio -> new Target(studio, null))
                        .orElseGet(() -> new Target(
                                null, com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode.NOT_VISITABLE));
            }
        };
    }

    private com.jeeklee.loft.world.application.service.WorldNavigationService service(
            WorldExecution execution, WorldClientDelivery delivery) {
        return new com.jeeklee.loft.world.application.service.WorldNavigationService(
                passwords, executor::execute, targets(), user -> own.allocatedTo(user), execution, delivery);
    }

    com.jeeklee.loft.world.application.service.WorldNavigationService gatewayService(
            WorldExecution execution,
            WorldClientDelivery delivery,
            FriendVisits visits,
            OwnStudios own,
            com.jeeklee.loft.studio.application.service.StudioEventService gatherings) {
        this.visits = visits;
        this.own = own;
        this.gatherings = gatherings;
        return service(execution, delivery);
    }

    void enter(
            ParticipantId user,
            ConnectionId connection,
            com.jeeklee.loft.protocol.v1.EnterStudio request,
            Consumer<WorldCommand> send,
            Runnable busy) {
        delegate.enter(user, connection, request.getStudioId(), request.getPassword(), send, busy);
    }

    void visit(
            ParticipantId user,
            ConnectionId connection,
            com.jeeklee.loft.protocol.v1.VisitFriendStudio request,
            FriendVisits visits,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        this.visits = visits;
        delegate.visit(user, connection, request.getFriendUserId(), request.getPassword(), send, refused, busy);
    }

    void visitOwn(
            ParticipantId user,
            ConnectionId connection,
            OwnStudios own,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        this.own = own;
        delegate.visitOwn(user, connection, send, refused, busy);
    }

    void visitGathering(
            ParticipantId user,
            ConnectionId connection,
            String id,
            com.jeeklee.loft.studio.application.service.StudioEventService gatherings,
            Consumer<WorldCommand> send,
            Consumer<ErrorCode> refused,
            Runnable busy) {
        this.gatherings = gatherings;
        delegate.visitGathering(user, connection, id, send, refused, busy);
    }

    void forget(ConnectionId connection) {
        delegate.forget(connection);
    }

    void close() {
        if (owner != null) owner.shutdownNow();
    }

    static ExecutorService pool() {
        AtomicInteger counter = new AtomicInteger();
        return new ThreadPoolExecutor(
                2,
                2,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(32),
                runnable -> {
                    Thread thread = new Thread(runnable, "studio-password-" + counter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }
}
