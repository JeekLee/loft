package com.jeeklee.loft.gathering.application.port;

import java.util.*;

public interface GatheringMembers {
    boolean isAdmin(UUID user);

    boolean exists(UUID user);
}
