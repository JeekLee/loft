package com.jeeklee.loft.studio.infrastructure.external.world;

import com.jeeklee.loft.studio.application.port.StudioAnnouncementAudience;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldAnnouncementAudience implements StudioAnnouncementAudience {
    private final WorldAccess worldAccess;

    @Override
    public boolean isInside(MemberId member, StudioId studio) {
        return worldAccess
                .spaceOf(member.value())
                .map(at -> studio.value().equals(at.studioId()))
                .orElse(false);
    }
}
