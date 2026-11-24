package com.jeeklee.loft.playback.infrastructure.external.world;

import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.StudioSignFeed;
import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.application.service.StudioSign;
import com.jeeklee.loft.playback.application.service.StudioSignDebouncer;
import com.jeeklee.loft.world.application.port.StudioSigns;
import com.jeeklee.loft.world.domain.model.studio.NeonSign;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Committed states are ordered on one dedicated executor; neither debounce nor world runs under a channel lock. */
@Component
public final class WorldStudioSigns implements StudioSignFeed, DisposableBean {
    private final ScheduledExecutorService executor;
    private final boolean enabled;
    private final StudioSignDebouncer debounce;

    @Autowired
    WorldStudioSigns(StudioSigns world, Clock clock, @Value("${loft.features.studio-neon:false}") boolean enabled) {
        this(world, clock, enabled, Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "studio-sign-feed");
            thread.setDaemon(true);
            return thread;
        }));
    }

    WorldStudioSigns(StudioSigns world, Clock clock, boolean enabled, ScheduledExecutorService executor) {
        this.executor = executor;
        this.enabled = enabled;
        PlaybackScheduler scheduler = new PlaybackScheduler() {
            @Override
            public Scheduled schedule(Instant at, Runnable task) {
                var future = executor.schedule(
                        task, Math.max(0, Duration.between(clock.instant(), at).toMillis()), TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            }

            @Override
            public Scheduled every(Duration period, Runnable task) {
                throw new UnsupportedOperationException("one-shot debounce only");
            }
        };
        debounce = new StudioSignDebouncer(
                clock,
                scheduler,
                (id, sign) -> world.set(
                        id,
                        switch (sign) {
                            case OFF -> NeonSign.OFF;
                            case LISTEN -> NeonSign.LISTEN;
                            case LIVE -> NeonSign.LIVE;
                        }));
    }

    @Override
    public void publish(PlaybackStateView state) {
        if (enabled && !state.channelId().isHall()) {
            executor.execute(
                    () -> state.channelId().studioId().ifPresent(id -> debounce.observe(id, StudioSign.from(state))));
        }
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
