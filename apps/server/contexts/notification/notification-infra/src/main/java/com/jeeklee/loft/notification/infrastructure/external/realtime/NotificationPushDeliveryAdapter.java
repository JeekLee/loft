package com.jeeklee.loft.notification.infrastructure.external.realtime;

import com.jeeklee.loft.notification.application.port.NotificationPushDelivery;
import com.jeeklee.loft.shared.support.realtime.RealtimeOutbound;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationPushDeliveryAdapter implements NotificationPushDelivery {
    private final RealtimeOutbound realtimeOutbound;

    @Override
    public int toUser(String user, byte[] frame) {
        return realtimeOutbound.toUser(user, frame);
    }
}
