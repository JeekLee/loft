package com.jeeklee.loft.notification.infrastructure.external.studio;

import com.jeeklee.loft.notification.application.port.PerformStudios;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The performer's own active allocated studio, through studio's public query (M22 R17a). */
@Component
@RequiredArgsConstructor
class StudioPerformStudios implements PerformStudios {
    private final StudioQueries studioQueries;

    @Override
    public Optional<Place> ownedAllocated(UUID owner, String studioId) {
        return studioQueries
                .ownedActive(new MemberId(owner.toString()))
                .filter(s ->
                        s.kind() == StudioKind.ALLOCATED && s.studioId().value().equals(studioId))
                .map(s -> new Place(
                        s.location().floor().value(), s.location().slot().value()));
    }
}
