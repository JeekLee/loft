package com.jeeklee.loft.world.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.infrastructure.runtime.WorldOutboundPool;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.task.AsyncTaskExecutor;

class WorldExecutorBeansTest {
    @Test
    void worldPoolPreservesBootsVirtualApplicationExecutorLikeTheBase() {
        var runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration.class))
                .withPropertyValues("spring.threads.virtual.enabled=true");
        runner.run(context -> {
            assertThat(context).hasBean("applicationTaskExecutor");
            assertThat(context.getBean("applicationTaskExecutor", AsyncTaskExecutor.class)
                            .submit(() -> Thread.currentThread().isVirtual())
                            .get(5, TimeUnit.SECONDS))
                    .isTrue();
        });
        runner.withBean(
                        "worldOutboundExecutor",
                        WorldOutboundPool.class,
                        () -> new WorldRuntimeBeans().worldOutboundExecutor())
                .run(context -> {
                    assertThat(context).hasBean("applicationTaskExecutor");
                    assertThat(context.getBean("applicationTaskExecutor", AsyncTaskExecutor.class)
                                    .submit(() -> Thread.currentThread().isVirtual())
                                    .get(5, TimeUnit.SECONDS))
                            .isTrue();
                    var pool = context.getBean(WorldOutboundPool.class);
                    var written = new java.util.concurrent.CompletableFuture<Thread>();
                    pool.execute(() -> written.complete(Thread.currentThread()));
                    Thread thread = written.get(5, TimeUnit.SECONDS);
                    assertThat(thread.isVirtual()).isFalse();
                    assertThat(thread.isDaemon()).isTrue();
                    assertThat(thread.getName()).startsWith("world-out-");
                });
    }
}
