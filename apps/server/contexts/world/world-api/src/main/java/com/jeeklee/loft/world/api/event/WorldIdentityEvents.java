package com.jeeklee.loft.world.api.event;

import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.world.application.service.WorldSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldIdentityEvents {
    private final WorldSessionService worldSessionService;

    public record User(String userId) {}

    @IntegrationEventListener(value = "identity.nickname-changed", consumer = "world.nickname-changed")
    public void nickname(User event, DeliveryContext context) {
        worldSessionService.profileChanged(event.userId());
    }

    @IntegrationEventListener(value = "identity.avatar-changed", consumer = "world.avatar-changed")
    public void avatar(User event, DeliveryContext context) {
        worldSessionService.profileChanged(event.userId());
    }

    @IntegrationEventListener(value = "identity.user-deleted", consumer = "world.user-deleted")
    public void deleted(User event, DeliveryContext context) {
        worldSessionService.removed(event.userId());
    }
}
