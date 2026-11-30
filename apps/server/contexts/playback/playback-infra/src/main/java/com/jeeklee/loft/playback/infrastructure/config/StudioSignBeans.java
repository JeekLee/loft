package com.jeeklee.loft.playback.infrastructure.config;

import com.jeeklee.loft.playback.infrastructure.external.world.*;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
public class StudioSignBeans {
    @org.springframework.context.annotation.Bean(destroyMethod = "")
    SignThreads studioSignExecutor() {
        return new SignThreads(java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "studio-sign-feed");
            thread.setDaemon(true);
            return thread;
        }));
    }

    @org.springframework.context.annotation.Bean
    Debounce studioSignDebouncer(
            com.jeeklee.loft.world.api.internal.WorldPlaybackAccess world, java.time.Clock clock, SignThreads threads) {
        return new Debounce(WorldStudioSigns.debounce(world, clock, threads.executor()));
    }

    public record Debounce(com.jeeklee.loft.playback.application.service.StudioSignDebouncer value) {}

    public record SignThreads(java.util.concurrent.ScheduledExecutorService executor) {}
}
