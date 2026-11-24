package com.jeeklee.loft.library.application.port;

import java.util.UUID;

/** Account liveness, checked only after acquiring the writer lock. */
public interface LibraryAccounts {
    void requireExisting(UUID owner);
}
