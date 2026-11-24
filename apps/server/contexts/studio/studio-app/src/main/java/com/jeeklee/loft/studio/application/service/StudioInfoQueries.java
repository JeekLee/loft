package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries.ActiveStudio;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.List;
import org.springframework.stereotype.Service;

/** Member-facing active studio information with the same current owner lookup as the admin views. */
@Service
public class StudioInfoQueries {
    private final StudioQueries queries;
    private final StudioMembers members;

    public StudioInfoQueries(StudioQueries queries, StudioMembers members) {
        this.queries = queries;
        this.members = members;
    }

    public ActiveStudio get(StudioId id) {
        StudioView studio = queries.active(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        MemberId owner = studio.ownerId();
        return new ActiveStudio(
                studio, owner == null ? null : members.namesOf(List.of(owner)).get(owner));
    }
}
