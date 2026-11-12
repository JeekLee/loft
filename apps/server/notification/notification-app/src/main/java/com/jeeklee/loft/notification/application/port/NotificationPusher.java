package com.jeeklee.loft.notification.application.port;

import com.jeeklee.loft.notification.application.service.NotificationItem;
import java.util.*;

public interface NotificationPusher {
    void changed(UUID recipient, List<NotificationItem> upserted, long unreadCount);
}
