package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.playback.application.port.PlaybackMetrics;
import com.jeeklee.loft.playback.application.service.PerformMarginService;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.world.application.dto.EntryGrant;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.port.OwnStudios;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import java.time.Clock;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.socket.WebSocketSession;

final class TestRealtimeBeans {
    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock) {
        return worldRuntime(maps, properties, sender, closeSlow, clock, WorldMetrics.NONE);
    }

    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics) {
        return worldRuntime(maps, properties, sender, closeSlow, clock, metrics, false);
    }

    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            boolean voice) {
        return worldRuntime(maps, properties, sender, closeSlow, clock, WorldMetrics.NONE, voice);
    }

    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean voice) {
        return worldRuntime(maps, properties, sender, closeSlow, clock, metrics, voice, false);
    }

    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean voice,
            boolean perform) {
        return worldRuntime(
                maps,
                properties,
                sender,
                closeSlow,
                clock,
                metrics,
                voice,
                perform,
                com.jeeklee.loft.world.application.port.StudioBans.UNAVAILABLE);
    }

    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean voice,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans) {
        return worldRuntime(maps, properties, sender, closeSlow, clock, metrics, voice, perform, bans, false);
    }

    static WorldRuntime worldRuntime(
            WorldMaps maps,
            WorldProperties properties,
            WorldOutbound.Sender sender,
            Consumer<WebSocketSession> closeSlow,
            Clock clock,
            WorldMetrics metrics,
            boolean voice,
            boolean perform,
            com.jeeklee.loft.world.application.port.StudioBans bans,
            boolean studioNeon) {
        var runtime = new WorldRuntime(new WorldRuntime.Inputs(
                maps, properties, sender, closeSlow, clock, metrics, voice, perform, bans, studioNeon));
        runtime.afterPropertiesSet();
        return runtime;
    }

    static WorldGateway worldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world, profiles, (studio, user, password) -> EntryGrant.NONE, connections, properties, clock);
    }

    static WorldGateway worldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            StudioPasswords passwords,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world, profiles, passwords, new WorldBlocks(world, user -> Set.of()), connections, properties, clock);
    }

    static WorldGateway worldGateway(
            WorldRuntime world,
            ParticipantProfiles profiles,
            WorldBlocks blocks,
            RealtimeConnections connections,
            RealtimeProperties properties,
            Clock clock) {
        return worldGateway(
                world, profiles, (studio, user, password) -> EntryGrant.NONE, blocks, connections, properties, clock);
    }

    static WorldGateway worldGateway(
            WorldRuntime world,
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
            WorldRuntime world,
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
            WorldRuntime world,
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
                org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.service.StudioEventService.class),
                new FeatureProperties(false, false, false, false));
        gateway.afterPropertiesSet();
        return gateway;
    }

    static PlaybackRequests playbackRequests(WorldRuntime world, PlaybackEngine engine, PlaybackPushes pushes) {
        return playbackRequests(world, engine, pushes, new PerformMarginService(engine), PlaybackMetrics.NONE);
    }

    static PlaybackRequests playbackRequests(
            WorldRuntime world,
            PlaybackEngine engine,
            PlaybackPushes pushes,
            PerformMarginService margins,
            PlaybackMetrics metrics) {
        var bean = new PlaybackRequests(world, engine, margins, metrics, pushes.messages());
        bean.afterPropertiesSet();
        return bean;
    }

    static PerformStageEvents performStageEvents(WorldRuntime world, ApplicationEventPublisher events, Clock clock) {
        var bean = new PerformStageEvents(events, world, clock);
        bean.afterPropertiesSet();
        return bean;
    }

    static PerformStageEvents performStageEvents(
            ApplicationEventPublisher events, Clock clock, @org.jspecify.annotations.Nullable WorldRuntime world) {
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
