package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries.ActiveStudio;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Member-facing active studio information with the same current owner lookup as the admin views. */
@Service
@RequiredArgsConstructor
public class StudioInfoQueries {
    public ActiveStudioData getStudio(String id) {
        return ActiveStudioData.of(get(StudioIds.studio(id)));
    }

    private final StudioQueries studioQueries;
    private final StudioMembers studioMembers;

    public ActiveStudio get(StudioId id) {
        StudioView studio =
                studioQueries.active(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        MemberId owner = studio.ownerId();
        return new ActiveStudio(
                studio,
                owner == null ? null : studioMembers.namesOf(List.of(owner)).get(owner));
    }
}
