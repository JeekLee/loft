package com.jeeklee.loft.playback.application.port;

/** Durable receipts for the one-shot hall seed. Successful receipts join the hall add transaction. */
public interface HallSeedLedger {
    boolean completed(String key);

    boolean attempted(String key, String videoId);

    void record(String key, String videoId, String outcome);

    void complete(String key);
}
