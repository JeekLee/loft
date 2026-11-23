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
                .map(space -> space.equals(new com.jeeklee.loft.world.application.port.AudienceSpace.Room(
                        new com.jeeklee.loft.world.application.port.RoomId(studio.value()))))
                .orElse(false);
    }

    @Bean
    OccupancyFeed worldOccupancyFeed(WorldRuntime world) {
        return world.occupancy();
    }
}
