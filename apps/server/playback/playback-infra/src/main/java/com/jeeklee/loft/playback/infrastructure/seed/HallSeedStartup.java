package com.jeeklee.loft.playback.infrastructure.seed;

import com.jeeklee.loft.playback.application.service.HallPlaylistSeeder;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Startup only; local/dev/test default to an empty list. */
@Component
@ConditionalOnProperty(name = "loft.features.playback", havingValue = "true", matchIfMissing = true)
class HallSeedStartup implements ApplicationRunner {
    private final HallPlaylistSeeder seeder;
    private final String videoIds;

    HallSeedStartup(HallPlaylistSeeder seeder, @Value("${loft.playback.hall-seed.video-ids:}") String videoIds) {
        this.seeder = seeder;
        this.videoIds = videoIds;
    }

    @Override
    public void run(ApplicationArguments args) {
        seeder.seed(Arrays.stream(videoIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList());
    }
}
