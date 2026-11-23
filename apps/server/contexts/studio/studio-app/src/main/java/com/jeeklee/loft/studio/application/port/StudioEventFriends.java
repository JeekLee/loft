package com.jeeklee.loft.studio.application.port;

import java.util.*;

public interface StudioEventFriends {
    Set<UUID> friendsOf(UUID user);

    boolean areFriends(UUID a, UUID b);
}
