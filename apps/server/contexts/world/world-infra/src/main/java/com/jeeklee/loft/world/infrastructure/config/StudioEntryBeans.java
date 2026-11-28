package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.application.port.StudioEntryExecutor;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
class StudioEntryBeans {
    private static final int CHECKERS = 2;
    private static final int WAITING = 32;

    @Bean(destroyMethod = "close")
    AdmissionPool studioEntryExecutor() {
        return new AdmissionPool(pool());
    }

    record AdmissionPool(ExecutorService executorService) implements StudioEntryExecutor, AutoCloseable {
        @Override
        public void execute(Runnable task) {
            executorService.execute(task);
        }

        @Override
        public void close() {
            executorService.shutdownNow();
        }
    }

    private static ExecutorService pool() {
        AtomicInteger counter = new AtomicInteger();
        return new ThreadPoolExecutor(
                CHECKERS,
                CHECKERS,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(WAITING),
                runnable -> {
                    Thread thread = new Thread(runnable, "studio-password-" + counter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }
}
