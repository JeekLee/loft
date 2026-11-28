package com.jeeklee.loft.world.infrastructure.external.realtime;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.concurrent.Executor;
import java.util.function.*;

/** Protocol delivery wiring retained until PR 5. Callbacks only record or enqueue. */
public final class WorldDelivery {
    private final WorldMessages messages;
    private final WorldOutbound outbound;
    private volatile BiConsumer<ParticipantId, ConnectionId> joinRefusals = (u, c) -> {};
    private volatile BiConsumer<ParticipantId, ConnectionId> baselines = (u, c) -> {};
    private volatile Consumer<StageChange> stages = c -> {};

    public WorldDelivery(
            WorldSettings settings,
            WorldOutbound.Sender sender,
            Consumer<org.springframework.web.socket.WebSocketSession> closeSlow,
            Executor io,
            int resyncDepth,
            int closeDepth) {
        messages = new WorldMessages(settings.worldId(), settings.hearing());
        outbound = new WorldOutbound(messages, sender, io, resyncDepth, closeDepth, new WorldOutbound.Listener() {
            @Override
            public void resync(ParticipantId user, ConnectionId connection) {
                resync.accept(user, connection);
            }

            @Override
            public void overflow(org.springframework.web.socket.WebSocketSession socket) {
                closeSlow.accept(socket);
            }

            @Override
            public void joinRefused(ParticipantId user, ConnectionId connection) {
                joinRefusals.accept(user, connection);
            }

            @Override
            public void baseline(ParticipantId user, ConnectionId connection) {
                baselines.accept(user, connection);
            }

            @Override
            public void stageChanged(StageChange change) {
                stages.accept(change);
            }
        });
    }

    private volatile BiConsumer<ParticipantId, ConnectionId> resync = (u, c) -> {};

    public void onResync(BiConsumer<ParticipantId, ConnectionId> handler) {
        resync = handler;
    }

    public WorldOutbound outbound() {
        return outbound;
    }

    public WorldMessages messages() {
        return messages;
    }

    public void onJoinRefused(BiConsumer<ParticipantId, ConnectionId> handler) {
        joinRefusals = handler;
    }

    public void onBaseline(BiConsumer<ParticipantId, ConnectionId> handler) {
        baselines = handler;
    }

    public void onStageChange(Consumer<StageChange> handler) {
        stages = handler;
    }
}
