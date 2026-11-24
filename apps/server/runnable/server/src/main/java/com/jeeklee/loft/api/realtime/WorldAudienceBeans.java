package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The world actor's audience copy and occupancy feed as beans (M5 P6), for playback-infra's {@code
 * WorldChannelAudience} and {@code OccupancyRelay} (CONTEXT_MAP playback → world): the actor lives in {@link
 * WorldRuntime}, so the composition root hands its read ports to the BCs that may use them.
 */
@Configuration(proxyBeanMethods = false)
class WorldAudienceBeans {

    @Bean
    AudienceDirectory worldAudienceDirectory(WorldRuntime world) {
        return world.audience();
    }

    @Bean
    com.jeeklee.loft.studio.application.port.StudioAnnouncementAudience studioAnnouncementAudience(
            AudienceDirectory directory) {
        return (member, studio) -> directory
                .spaceOf(new com.jeeklee.loft.world.domain.model.common.ParticipantId(member.value()))
                .map(space -> space.equals(new com.jeeklee.loft.world.application.dto.AudienceSpace.Room(
                        new com.jeeklee.loft.world.application.dto.RoomId(studio.value()))))
                .orElse(false);
    }

    @Bean
    OccupancyFeed worldOccupancyFeed(WorldRuntime world) {
        return world.occupancy();
    }

    @Bean
    WorldBlocks.Source worldBlockSource(com.jeeklee.loft.social.application.service.BlockService blocks) {
        return blocker ->
                blocks.blockedIdsOf(com.jeeklee.loft.social.domain.model.common.UserId.of(blocker.value())).stream()
                        .map(id -> new com.jeeklee.loft.world.domain.model.common.ParticipantId(id.toString()))
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Bean
    PlaybackMessages playbackMessages(WorldRuntime world) {
        return new PlaybackMessages(
                world.worldId(), world.audience().hallFloor().value());
    }

    @Bean
    WorldRuntime.Inputs worldRuntimeInputs(
            com.jeeklee.loft.world.application.port.FloorMaps maps,
            WorldProperties properties,
            RealtimeConnections connections,
            java.time.Clock clock,
            io.micrometer.core.instrument.MeterRegistry meters,
            com.jeeklee.loft.api.config.FeatureProperties features,
            com.jeeklee.loft.world.application.port.StudioBans bans) {
        return new WorldRuntime.Inputs(
                maps.load(),
                properties,
                connections::send,
                socket -> connections.close(socket, org.springframework.web.socket.CloseStatus.SESSION_NOT_RELIABLE),
                clock,
                new MicrometerWorldMetrics(meters),
                features.voice(),
                features.perform(),
                bans,
                features.studioNeon());
    }

    @Bean
    SocketCommandThrottle worldQueries(java.time.Clock clock) {
        return new SocketCommandThrottle(WorldGateway.QUERIES_PER_SECOND, clock);
    }

    @Bean
    SocketCommandThrottle worldJoins(java.time.Clock clock) {
        return new SocketCommandThrottle(WorldGateway.JOINS_PER_SECOND, clock);
    }

    @Bean
    InboundBudget inboundBudget(RealtimeProperties p, java.time.Clock clock) {
        return InboundBudget.create(p.inboundFramesPerSecond(), p.inboundBurst(), p.inboundAbuseCloseAfter(), clock);
    }

    @Bean(destroyMethod = "")
    StudioEntryRequests studioEntryRequests(com.jeeklee.loft.world.application.port.StudioPasswords passwords) {
        var pool = StudioEntryRequests.pool();
        return new StudioEntryRequests(passwords, pool, pool);
    }

    @Bean(destroyMethod = "")
    RealtimeConnections.CloseThreads realtimeCloseThreads() {
        return new RealtimeConnections.CloseThreads(RealtimeConnections.newCloseExecutor());
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean(RealtimeSendOverflow.class)
    RealtimeSendOverflow realtimeSendOverflow() {
        return RealtimeSendOverflow.CLOSE;
    }

    @Bean
    java.time.Duration worldLookupWait() {
        return java.time.Duration.ofMillis(500);
    }

    @Bean
    RealtimeConnections.SendLimits realtimeSendLimits(RealtimeProperties properties) {
        return RealtimeConnections.SendLimits.from(properties);
    }
}
