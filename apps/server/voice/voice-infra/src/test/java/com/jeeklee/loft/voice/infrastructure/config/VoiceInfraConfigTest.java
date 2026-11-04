package com.jeeklee.loft.voice.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.voice.application.service.VoiceService;
import com.jeeklee.loft.voice.infrastructure.livekit.LiveKitProperties;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The flag decides everything (Ruling R17): off = no voice bean and no LiveKit settings needed. */
class VoiceInfraConfigTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(VoiceInfraConfig.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
            .withBean(ParticipantProfiles.class, () -> participant -> Optional.empty());

    @Test
    void offByDefaultWithoutAnyLiveKitSetting() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(VoiceService.class);
            assertThat(context).doesNotHaveBean(LiveKitProperties.class);
        });
    }

    @Test
    void onWithoutLiveKitSettingsStopsTheStartupNamingTheProperty() {
        runner.withPropertyValues("loft.features.voice=true").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessageContaining("loft.voice.livekit.url");
        });
    }

    @Test
    void onWithSettingsHasTheVoiceUseCase() {
        runner.withPropertyValues(
                        "loft.features.voice=true",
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
