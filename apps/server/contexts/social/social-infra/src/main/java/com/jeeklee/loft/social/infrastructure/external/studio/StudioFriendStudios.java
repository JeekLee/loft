package com.jeeklee.loft.social.infrastructure.external.studio;

import com.jeeklee.loft.social.application.port.FriendStudios;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.studio.application.dto.StudioData;
import com.jeeklee.loft.studio.application.service.*;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StudioFriendStudios implements FriendStudios {
    private final StudioQueryPresentationService studioQueryPresentationService;

    public Optional<Studio> allocated(UserId owner) {
        return studioQueryPresentationService
                .ownedActiveData(owner.toString())
                .filter(s -> "ALLOCATED".equals(s.kind()))
                .map(StudioFriendStudios::view);
    }

    public Optional<Studio> find(String id) {
        return studioQueryPresentationService.activeData(id).map(StudioFriendStudios::view);
    }

    private static Studio view(StudioData s) {
        return new Studio(s.studioId(), s.name(), s.floor(), s.locked());
    }
}
