package com.jeeklee.loft.notification.infrastructure.external.realtime;

import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.notification.application.port.NotificationPusher;
import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Keeps the after-commit snapshot and synchronous enqueue under the existing recipient delivery lock. */
@Component
@RequiredArgsConstructor
public class NotificationChangePushes implements NotificationPusher {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Changed(String recipient, List<NotificationItem> items, long unreadCount) {}

    @Override
    public void changed(UUID recipient, List<NotificationItem> items, long unreadCount) {
        inProcessIntegrationEvents.publish(
                "notification.view-changed", new Changed(recipient.toString(), items, unreadCount));
    }
}
