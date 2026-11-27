package com.jeeklee.loft.world.application.port;

/** World-specific handoff; deliberately not a JDK Executor or an application task-executor candidate. */
@FunctionalInterface
public interface WorldDeliveryExecutor {
    void execute(Runnable action);
}
