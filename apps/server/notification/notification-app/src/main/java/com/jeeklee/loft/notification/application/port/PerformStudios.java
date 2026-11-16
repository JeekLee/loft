package com.jeeklee.loft.notification.application.port;

import java.util.Optional;
import java.util.UUID;

/** Notification's view of studio for perform alerts (M22 R17a). */
public interface PerformStudios {
    /** Where {@code studioId} is, only when it is the active allocated studio of {@code owner}. */
    Optional<Place> ownedAllocated(UUID owner, String studioId);

    record Place(int floor, int slot) {}
}
