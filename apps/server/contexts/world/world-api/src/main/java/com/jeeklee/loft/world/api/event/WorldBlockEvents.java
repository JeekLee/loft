package com.jeeklee.loft.world.api.event;

import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.world.application.service.WorldBlocks;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldBlockEvents {
    private final WorldBlocks worldBlocks;

    public record Block(String blocker, String blocked) {}

    @IntegrationEventListener(value = "social.user-blocked", consumer = "world.user-blocked")
    public void blocked(Block event, DeliveryContext context) {
        worldBlocks.blocked(event.blocker(), event.blocked());
    }

    @IntegrationEventListener(value = "social.user-unblocked", consumer = "world.user-unblocked")
    public void unblocked(Block event, DeliveryContext context) {
        worldBlocks.unblocked(event.blocker(), event.blocked());
    }
}
