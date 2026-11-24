package com.jeeklee.loft.voice.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.voice.application.service.VoiceService;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** LiveKit settings are required; the service is registered unconditionally. */
class VoiceInfraConfigTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(VoiceInfraConfig.class, VoiceService.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
            .withBean(ParticipantProfiles.class, () -> participant -> Optional.empty());

    @Test
    void withoutLiveKitSettingsStopsTheStartupNamingTheProperty() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessageContaining("loft.voice.livekit.url");
        });
    }

    @Test
    void withSettingsHasTheVoiceUseCase() {
        runner.withPropertyValues(
                        "loft.voice.livekit.url=wss://lk.example.test",
                        "loft.voice.livekit.api-key=k",
                        "loft.voice.livekit.api-secret=s")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(VoiceService.class);
                    assertThat(context.getBean(LiveKitProperties.class).tokenTtl())
                            .hasMinutes(10);
                });
    }
}
