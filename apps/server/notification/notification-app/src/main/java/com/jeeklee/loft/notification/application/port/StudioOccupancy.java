package com.jeeklee.loft.notification.application.port;

import java.util.UUID;

/**
 * Whether someone is inside a studio room right now (M22 R17c), read from the world's published membership copy:
 * never blocks and never waits on the world actor.
 */
@FunctionalInterface
public interface StudioOccupancy {
    boolean inside(UUID user, String studioId);
}
