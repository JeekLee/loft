package com.jeeklee.loft.studio.infrastructure.external.realtime;

import com.jeeklee.loft.shared.support.realtime.RealtimeOutbound;
import com.jeeklee.loft.studio.application.port.StudioPushDelivery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StudioPushDeliveryAdapter implements StudioPushDelivery {
    private final RealtimeOutbound realtimeOutbound;

    @Override
    public void toAll(byte[] frame) {
        realtimeOutbound.toAll(frame);
    }
}
