package com.jeeklee.loft.playback.application.port;

/** A single bounded FIFO worker; this port deliberately does not extend the JDK Executor. */
public interface PlaybackPushExecutor {
    void submit(String connection, Runnable task);
}
