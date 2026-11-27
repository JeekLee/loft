package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.shared.support.realtime.InboundBudget;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.SocketCommandThrottle;
import com.jeeklee.loft.world.application.port.AudienceDirectory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Remaining protocol and cross-context adapter wiring for PR 5. The runtime and its published audience/occupancy
 * beans are owned by world infrastructure; this composition root never reaches the execution host.
 */
@Configuration(proxyBeanMethods = false)
class WorldAudienceBeans {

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
    WorldBlocks.Source worldBlockSource(com.jeeklee.loft.social.application.service.BlockService blocks) {
        return blocker ->
                blocks.blockedIdsOf(com.jeeklee.loft.social.domain.model.common.UserId.of(blocker.value())).stream()
                        .map(id -> new com.jeeklee.loft.world.domain.model.common.ParticipantId(id.toString()))
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Bean
    PlaybackMessages playbackMessages(WorldRealtime world) {
        return new PlaybackMessages(
                world.worldId(), world.audience().hallFloor().value());
    }

    @Bean
    WorldDelivery worldDelivery(
            com.jeeklee.loft.world.application.port.WorldDeliverySettings settings,
            RealtimeConnections connections,
            @org.springframework.beans.factory.annotation.Qualifier("worldOutboundExecutor")
                    java.util.concurrent.Executor io) {
        return new WorldDelivery(
                com.jeeklee.loft.world.application.dto.WorldSettings.defaults(),
                connections::send,
                socket -> connections.close(socket, org.springframework.web.socket.CloseStatus.SESSION_NOT_RELIABLE),
                io,
                settings.resyncDepth(),
                settings.closeDepth());
    }

    @Bean
    WorldOutbound worldOutbound(WorldDelivery delivery) {
        return delivery.outbound();
    }

    @Bean
    org.springframework.beans.factory.InitializingBean worldResync(
            WorldDelivery delivery, com.jeeklee.loft.world.application.service.WorldFacade facade) {
        return () -> delivery.onResync(
                (user, connection) -> facade.tell(new com.jeeklee.loft.world.application.dto.WorldInput.RequestSnapshot(
                        user.value(), connection.value())));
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

    @Bean
    java.time.Duration worldLookupWait() {
        return java.time.Duration.ofMillis(500);
    }
}
