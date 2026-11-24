package com.jeeklee.loft.voice.infrastructure.config;

import com.jeeklee.loft.voice.application.VoiceFeature;
import com.jeeklee.loft.voice.application.service.VoiceService;
import com.jeeklee.loft.voice.infrastructure.external.livekit.LiveKitRoomAdmin;
import com.jeeklee.loft.voice.infrastructure.external.livekit.LiveKitTokenIssuer;
import com.jeeklee.loft.voice.infrastructure.external.world.WorldVoiceDirectory;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import io.livekit.server.RoomServiceClient;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Every voice bean, and only when {@code loft.features.voice=true} (Ruling R17). With the flag off nothing here
 * exists: {@code loft.voice.livekit.*} is neither bound nor checked, no LiveKit client is made, and {@code
 * POST /api/voice/token} does not exist (the controller has the same condition). With it on, a missing or malformed LiveKit setting stops the
 * server at startup ({@link LiveKitProperties}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = VoiceFeature.ENABLED_PROPERTY, havingValue = "true")
@EnableConfigurationProperties(LiveKitProperties.class)
public class VoiceInfraConfig {

    @Bean
    LiveKitTokenIssuer liveKitTokenIssuer(LiveKitProperties properties, Clock clock) {
        return new LiveKitTokenIssuer(properties, clock);
    }

    @Bean(destroyMethod = "close")
    LiveKitCalls liveKitCalls() {
        return new LiveKitCalls(Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("voice-livekit-", 0).factory()));
    }

    @Bean
    LiveKitRoomAdmin liveKitRoomAdmin(LiveKitProperties properties, LiveKitCalls calls, MeterRegistry meters) {
        // HTTP logging off: the SDK's logger would print the Authorization header (a signed admin token).
        RoomServiceClient client =
                RoomServiceClient.create(properties.serverApiUrl(), properties.apiKey(), properties.apiSecret(), false);
        return new LiveKitRoomAdmin(
                LiveKitRoomAdmin.RoomApi.of(client),
                calls.executor(),
                LiveKitRoomAdmin.counter(meters, "removed"),
                LiveKitRoomAdmin.counter(meters, "absent"),
                LiveKitRoomAdmin.counter(meters, "failed"));
    }

    @Bean
    WorldVoiceDirectory worldVoiceDirectory(ParticipantProfiles profiles) {
        return new WorldVoiceDirectory(
                profiles,
                com.jeeklee.loft.world.application.dto.WorldSettings.defaults().worldId());
    }

    @Bean
    VoiceService voiceService(WorldVoiceDirectory directory, LiveKitTokenIssuer tokens, LiveKitRoomAdmin rooms) {
        return new VoiceService(directory, tokens, rooms);
    }

    /**
     * The executor LiveKit calls run on (one virtual thread per call). Wrapped, not a bean of type {@code
     * Executor}: an {@code Executor} bean would replace Spring Boot's default task executor.
     */
    record LiveKitCalls(ExecutorService executor) implements AutoCloseable {
        @Override
        public void close() {
            executor.shutdownNow();
        }
    }
}
