package com.jeeklee.loft.track.application.port;

import java.util.UUID;

/** Account liveness, checked only after acquiring the writer lock. */
public interface TrackAccounts {
    void requireExisting(UUID owner);
}
