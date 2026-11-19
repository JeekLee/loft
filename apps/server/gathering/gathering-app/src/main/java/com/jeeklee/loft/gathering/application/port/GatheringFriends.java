package com.jeeklee.loft.gathering.application.port;

import java.util.*;

public interface GatheringFriends {
    Set<UUID> friendsOf(UUID user);

    boolean areFriends(UUID a, UUID b);
}
