package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.support.TestContainersConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

/** Full production composition in the unit gate; no requests or business mutations. */
@SpringBootTest(
        classes = LoftApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "loft.events.dispatcher-enabled=false",
            "spring.datasource.hikari.minimum-idle=0",
            "spring.security.oauth2.client.registration.google.client-id=test-client-id",
            "spring.security.oauth2.client.registration.google.client-secret=test-client-secret",
            "loft.voice.livekit.url=ws://127.0.0.1:9",
            "loft.voice.livekit.api-key=test-livekit-key",
            "loft.voice.livekit.api-secret=test-livekit-secret-for-composition"
        })
@Import(TestContainersConfig.class)
class RealtimeBeanCompositionTest {
    @Autowired
    ApplicationContext applicationContext;

    @Test
    void requiredRealtimeBoundariesHaveExactlyOneBean() {
        for (Class<?> boundary : List.of(
                com.jeeklee.loft.shared.support.realtime.RealtimeConnections.class,
                com.jeeklee.loft.shared.support.realtime.RealtimeRoutes.class,
                com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler.class,
                com.jeeklee.loft.shared.support.event.EventRegistry.class,
                com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents.class,
                com.jeeklee.loft.identity.api.event.ProfileEvents.class,
                com.jeeklee.loft.social.api.event.BlockEvents.class,
                com.jeeklee.loft.studio.api.event.DirectoryEvents.class,
                com.jeeklee.loft.studio.api.event.AnnouncementEvents.class,
                com.jeeklee.loft.world.api.event.AudienceEvents.class,
                com.jeeklee.loft.world.api.internal.WorldAccess.class,
                com.jeeklee.loft.world.api.internal.WorldPlaybackAccess.class,
                com.jeeklee.loft.world.application.port.WorldExecution.class,
                com.jeeklee.loft.world.application.port.WorldClientDelivery.class,
                com.jeeklee.loft.world.application.port.WorldWireDelivery.class,
                com.jeeklee.loft.world.application.port.WorldDeliveryExecutor.class,
                com.jeeklee.loft.identity.application.port.SocketLogins.class,
                com.jeeklee.loft.identity.application.service.TokenIssuance.class,
                com.jeeklee.loft.playback.application.port.PlaybackAudience.class,
                com.jeeklee.loft.social.application.port.SocialPushDelivery.class,
                com.jeeklee.loft.studio.application.port.StudioPushDelivery.class,
                com.jeeklee.loft.notification.application.port.NotificationPushDelivery.class)) {
            assertThat(applicationContext.getBeansOfType(boundary))
                    .as("unique runtime boundary %s", boundary.getName())
                    .hasSize(1);
        }
    }
}
