package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.command.WorldCommand;

/**
 * Times the commands the world actor handles (on the actor thread; the implementation must only record). The tick's
 * time is the cost of one 20 Hz position batch for every floor (ADR-0010, load smoke). The actor never reads a clock
 * for this: the implementation owns the time source.
 */
@FunctionalInterface
public interface WorldMetrics {

    /** Records nothing (unit tests, no metrics registry). */
    WorldMetrics NONE = command -> () -> {};

    /** Starts timing {@code command}; the actor stops the sample when the command and its sends are done. */
    Sample start(WorldCommand command);

    /** One running measurement. */
    @FunctionalInterface
    interface Sample {
        void stop();
    }
}
