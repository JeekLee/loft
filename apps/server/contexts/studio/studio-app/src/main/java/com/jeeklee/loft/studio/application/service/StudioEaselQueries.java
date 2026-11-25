package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class StudioEaselQueries {

    private final StudioInfoQueries studioInfoQueries;
    private final StudioAnnouncementService studioAnnouncementService;

    public record Easel(StudioAdminQueries.ActiveStudio active, StudioAnnouncementService.Visitor announcements) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Easel get(StudioId id) {
        var active = studioInfoQueries.get(id);
        if (active.studio().kind() != StudioKind.ALLOCATED
                || active.owner() == null
                || active.studio().ownerId() == null) throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
        return new Easel(active, studioAnnouncementService.easel(id));
    }
}
