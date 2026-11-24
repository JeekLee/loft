package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.infrastructure.listener.*;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class StudioRelayBeans {
    @org.springframework.context.annotation.Bean(destroyMethod = "")
    StudioEventRelay.RelayThreads studioRelayThreads() {
        var executor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "world-studio-sync");
            thread.setDaemon(true);
            return thread;
        });
        return new StudioEventRelay.RelayThreads(
                new StudioEventRelay.Sync() {
                    public void execute(Runnable task) {
                        executor.execute(task);
                    }

                    public void schedule(java.time.Duration delay, Runnable task) {
                        java.util.concurrent.ScheduledFuture<?> unused =
                                executor.schedule(task, delay.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
                    }
                },
                executor);
    }
}
