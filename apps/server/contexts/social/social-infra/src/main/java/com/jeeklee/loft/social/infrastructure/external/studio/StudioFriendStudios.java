package com.jeeklee.loft.social.infrastructure.external.studio;

import com.jeeklee.loft.social.application.port.FriendStudios;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StudioFriendStudios implements FriendStudios {
    private final StudioQueries studioQueries;

    public Optional<Studio> allocated(UserId owner) {
        return studioQueries
                .ownedActive(new MemberId(owner.toString()))
                .filter(s -> s.kind() == StudioKind.ALLOCATED)
                .map(StudioFriendStudios::view);
    }

    public Optional<Studio> find(String id) {
        return studioQueries.active(new StudioId(id)).map(StudioFriendStudios::view);
    }

    private static Studio view(StudioView s) {
        return new Studio(
                s.studioId().value(), s.name().value(), s.location().floor().value(), s.locked());
    }
}
