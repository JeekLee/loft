package com.jeeklee.loft.playback.infrastructure.scheduler;

import com.jeeklee.loft.playback.application.port.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.*;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BoundedPlaybackPushExecutor implements PlaybackPushExecutor, InitializingBean, DisposableBean {
    private static final System.Logger LOG = System.getLogger(BoundedPlaybackPushExecutor.class.getName());
    private final PlaybackMetrics playbackMetrics;
    private final AtomicInteger counter = new AtomicInteger();
    private final ThreadPoolExecutor pushes =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(4096), task -> {
                var thread = new Thread(task, "playback-push-" + counter.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            });

    @Override
    public void submit(String connection, Runnable task) {
        try {
            pushes.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException failure) {
                    LOG.log(System.Logger.Level.WARNING, "Could not send playback to " + connection, failure);
                }
            });
        } catch (RejectedExecutionException failure) {
            playbackMetrics.pushDropped();
            LOG.log(System.Logger.Level.WARNING, "Playback push queue full; dropped state for " + connection);
        }
    }

    @Override
    public void afterPropertiesSet() {
        playbackMetrics.pushQueue(() -> pushes.getQueue().size());
    }

    @Override
    public void destroy() {
        pushes.shutdownNow();
    }
}
