package com.jeeklee.loft.social.infrastructure.external.realtime;

import com.jeeklee.loft.shared.support.realtime.RealtimeOutbound;
import com.jeeklee.loft.social.application.port.SocialPushDelivery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SocialPushDeliveryAdapter implements SocialPushDelivery {
    private final RealtimeOutbound realtimeOutbound;

    @Override
    public int toUser(String user, byte[] frame) {
        return realtimeOutbound.toUser(user, frame);
    }
}
