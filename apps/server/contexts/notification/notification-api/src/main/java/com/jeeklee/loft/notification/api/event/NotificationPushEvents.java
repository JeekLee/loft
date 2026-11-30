package com.jeeklee.loft.notification.api.event;

import com.jeeklee.loft.notification.api.realtime.NotificationPushes;
import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationPushEvents {
    private final NotificationPushes notificationPushes;

    public record Changed(String recipient, List<NotificationItem> items, long unreadCount) {}

    @IntegrationEventListener(value = "notification.view-changed", consumer = "notification.view-push")
    public void changed(Changed event, DeliveryContext context) {
        notificationPushes.changed(event.recipient(), event.items(), event.unreadCount());
    }
}
