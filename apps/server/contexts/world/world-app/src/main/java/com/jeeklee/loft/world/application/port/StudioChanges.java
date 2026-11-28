package com.jeeklee.loft.world.application.port;
/** Committed directory facts; implementations enqueue work, never read on the actor thread. */
public interface StudioChanges {
    void refresh(String id);

    void closed(String id);

    void floorAdded(String floor);
}
