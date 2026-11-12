package com.jeeklee.loft.notification.application.port;

import java.util.*;

public interface NotificationMembers {
    record Member(String displayName, String tag) {}

    Map<UUID, Member> findAll(Set<UUID> ids);
}
