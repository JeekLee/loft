package com.jeeklee.loft.shared.support.realtime;

/** Fixed outcomes only: transport cleanup observations carry no subject or credential. */
@FunctionalInterface
public interface AuthCleanupObserver {
    enum Result {
        OK,
        FAILED,
        EXHAUSTED
    }

    void onRetry(Result result);
}
