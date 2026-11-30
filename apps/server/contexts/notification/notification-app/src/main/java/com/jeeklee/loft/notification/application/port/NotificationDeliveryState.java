package com.jeeklee.loft.notification.application.port;

import java.util.List;
import java.util.UUID;

public interface NotificationDeliveryState {
    void lockUsers(List<UUID> users);

    boolean deleted(UUID user);

    void deleteUser(UUID user);

    void redact(List<String> messageIds, String preview);

    String preview(String messageId, String fallback);
}
