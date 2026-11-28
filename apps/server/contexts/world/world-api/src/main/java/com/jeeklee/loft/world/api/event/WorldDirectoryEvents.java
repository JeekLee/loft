package com.jeeklee.loft.world.api.event;

import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.world.application.port.StudioChanges;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldDirectoryEvents {
    private final StudioChanges studioChanges;

    public record Studio(String studioId) {}

    public record Floor(String floor) {}

    @IntegrationEventListener(value = "studio.directory-changed", consumer = "world.directory-changed")
    public void changed(Studio event, DeliveryContext context) {
        studioChanges.refresh(event.studioId());
    }

    @IntegrationEventListener(value = "studio.directory-closed", consumer = "world.directory-closed")
    public void closed(Studio event, DeliveryContext context) {
        studioChanges.closed(event.studioId());
    }

    @IntegrationEventListener(value = "studio.floor-added", consumer = "world.floor-added")
    public void floor(Floor event, DeliveryContext context) {
        studioChanges.floorAdded(event.floor());
    }
}
