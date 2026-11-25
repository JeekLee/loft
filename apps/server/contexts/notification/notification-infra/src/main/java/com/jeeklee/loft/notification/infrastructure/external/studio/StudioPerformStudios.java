package com.jeeklee.loft.notification.infrastructure.external.studio;

import com.jeeklee.loft.notification.application.port.PerformStudios;
import com.jeeklee.loft.studio.application.service.StudioQueryPresentationService;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The performer's own active allocated studio, through studio's public query (M22 R17a). */
@Component
@RequiredArgsConstructor
class StudioPerformStudios implements PerformStudios {
    private final StudioQueryPresentationService studioQueryPresentationService;

    @Override
    public Optional<Place> ownedAllocated(UUID owner, String studioId) {
        return studioQueryPresentationService
                .ownedActiveData(owner.toString())
                .filter(s -> "ALLOCATED".equals(s.kind()) && s.studioId().equals(studioId))
                .map(s -> new Place(s.floor(), s.slot()));
    }
}
