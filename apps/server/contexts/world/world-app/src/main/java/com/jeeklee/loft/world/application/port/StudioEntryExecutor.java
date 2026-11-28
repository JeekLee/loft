package com.jeeklee.loft.world.application.port;
/** Bounded admission work. Deliberately not a Spring-discoverable JDK Executor; infra owns its pool. */
@FunctionalInterface
public interface StudioEntryExecutor {
    void execute(Runnable task);
}
