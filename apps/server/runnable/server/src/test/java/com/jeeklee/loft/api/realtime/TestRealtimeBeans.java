package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.application.service.PerformMarginService;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.shared.support.realtime.InboundBudget;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeRoutes;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import com.jeeklee.loft.shared.support.realtime.SocketCommandThrottle;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.world.application.dto.EntryGrant;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.port.OwnStudios;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldDelivery;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldOutbound;
import java.time.Clock;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.socket.WebSocketSession;

final class TestRealtimeBeans {
    static com.jeeklee.loft.identity.application.port.SocketLogins socketLogins(RealtimeConnections connections) {
        return new com.jeeklee.loft.identity.application.port.SocketLogins() {
            public void closeUser(String id) {
                connections.closeUser(id, RealtimeConnections.CloseCause.SUBJECT_REMOVED);
            }

            public void closeHttpSession(String id) {
                connections.closeHttpSession(id);
            }
        };
    }

    static RealtimeWebSocketHandler handler(
            Clock clock, RealtimeConnections connections, RealtimeLoginCheck login, WorldGateway world) {
        return handler(
                clock, connections, login, world, socket -> connections.send(socket, ServerMessages.emptyPlayback()));
    }

    static RealtimeWebSocketHandler handler(
            Clock clock,
            RealtimeConnections connections,
            RealtimeLoginCheck login,
            WorldGateway world,
            Consumer<WebSocketSession> playback) {
        return handler(clock, connections, login, world, playback, (socket, report) -> {});
    }

    static RealtimeWebSocketHandler handler(
            Clock clock,
            RealtimeConnections connections,
            RealtimeLoginCheck login,
            WorldGateway world,
            Consumer<WebSocketSession> playback,
            java.util.function.BiConsumer<WebSocketSession, com.jeeklee.loft.protocol.v1.PerformMarginReport> margins) {
        var routes = RealtimeRoutes.builder();
        WorldGateway.registerRoutes(routes, world::handle);
        PlaybackRequests.registerRoutes(routes, playback, margins);
        return new RealtimeWebSocketHandler(clock, connections, login, world, routes.build());
    }

    static TestWorldRealtime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock) {
        return worldRuntime(maps, properties, sender, closeSlow, clock, WorldMetrics.NONE);
    }

    static TestWorldRealtime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics) {
        return worldRuntime(
                maps,
                properties,
                sender,
                closeSlow,
                clock,
                metrics,
                com.jeeklee.loft.world.application.port.StudioBans.UNAVAILABLE);
    }

    static TestWorldRealtime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            com.jeeklee.loft.world.application.port.StudioBans bans) {
        var io = com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime.outboundExecutor();
        var delivery = new WorldDelivery(
                com.jeeklee.loft.world.application.dto.WorldSettings.defaults(),
                sender,
                closeSlow,
                io,
                properties.resyncDepth(),
                properties.closeDepth());
        var host = new com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime(
                new com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime.Inputs(
                        maps, properties, delivery.outbound(), delivery.outbound(), io, clock, metrics, bans));
        host.afterPropertiesSet();
        var facade = new com.jeeklee.loft.world.application.service.WorldFacade(host);
        delivery.onResync(
                (user, connection) -> facade.tell(new com.jeeklee.loft.world.application.dto.WorldInput.RequestSnapshot(
                        user.value(), connection.value())));
        return new TestWorldRealtime(facade, delivery, host, io);
    }

    static WorldGateway worldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world, profiles, (studio, user, password) -> EntryGrant.NONE, connections, properties, clock);
    }

    static WorldGateway worldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world, profiles, passwords, new WorldBlocks(world, user -> Set.of()), connections, properties, clock);
    }

    static WorldGateway worldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world, profiles, (studio, user, password) -> EntryGrant.NONE, blocks, connections, properties, clock);
    }

    static WorldGateway worldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world,
                profiles,
                passwords,
                blocks,
                connections,
                properties,
                clock,
                (me, friend) -> new FriendVisits.Refused(FriendVisits.Refusal.NOT_FRIEND));
    }

    static WorldGateway worldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock,
            FriendVisits friendVisits) {
        return worldGateway(
                world,
                profiles,
                passwords,
                blocks,
                connections,
                properties,
                clock,
                friendVisits,
                owner -> java.util.Optional.empty());
    }

    static WorldGateway worldGateway(
            WorldRealtime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock,
            FriendVisits friendVisits,
            OwnStudios ownStudios) {
        var gateway = new WorldGateway(
                world,
                profiles,
                blocks,
                connections,
                new SocketCommandThrottle(WorldGateway.QUERIES_PER_SECOND, clock),
                new SocketCommandThrottle(WorldGateway.JOINS_PER_SECOND, clock),
                InboundBudget.create(
                        properties.inboundFramesPerSecond(),
                        properties.inboundBurst(),
                        properties.inboundAbuseCloseAfter(),
                        clock),
                TestRealtimeBeans.studioEntryRequests(passwords),
                friendVisits,
                ownStudios,
                org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.service.StudioEventService.class));
        gateway.afterPropertiesSet();
        return gateway;
    }

    static PlaybackRequests playbackRequests(
            com.jeeklee.loft.world.api.internal.WorldAccess world, PlaybackEngine engine, PlaybackPushes pushes) {
        return playbackRequests(world, engine, pushes, new PerformMarginService(engine), PlaybackMetrics.NONE);
    }

    static PlaybackRequests playbackRequests(
            com.jeeklee.loft.world.api.internal.WorldAccess world,
            PlaybackEngine engine,
            PlaybackPushes pushes,
            PerformMarginService margins,
            PlaybackMetrics metrics) {
        var bean = new PlaybackRequests(world, engine, margins, metrics, pushes.messages());
        bean.afterPropertiesSet();
        return bean;
    }

    static PerformStageEvents performStageEvents(WorldRealtime world, ApplicationEventPublisher events, Clock clock) {
        var bean = new PerformStageEvents(events, world, clock);
        bean.afterPropertiesSet();
        return bean;
    }

    static PerformStageEvents performStageEvents(
            ApplicationEventPublisher events, Clock clock, @org.jspecify.annotations.Nullable WorldRealtime world) {
        var bean = new PerformStageEvents(events, world, clock);

        return bean;
    }

    static PerformStageEvents performStageEvents(ApplicationEventPublisher events, Clock clock) {
        return performStageEvents(events, clock, null);
    }

    static StudioEntryRequests studioEntryRequests(StudioPasswords passwords) {
        var pool = StudioEntryRequests.pool();
        return new StudioEntryRequests(passwords, pool, pool);
    }

    static StudioEntryRequests studioEntryRequests(StudioPasswords passwords, java.util.concurrent.Executor checks) {
        return new StudioEntryRequests(passwords, checks, null);
    }
}
