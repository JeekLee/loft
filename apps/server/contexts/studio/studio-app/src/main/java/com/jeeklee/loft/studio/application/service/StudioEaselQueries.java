package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;

import com.jeeklee.loft.shared.exception.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class StudioEaselQueries {
    private final StudioInfoQueries studios;
    private final StudioAnnouncementService announcements;

    public StudioEaselQueries(StudioInfoQueries studios, StudioAnnouncementService announcements) {
        this.studios = studios;
        this.announcements = announcements;
    }

    public record Easel(StudioAdminQueries.ActiveStudio active, StudioAnnouncementService.Visitor announcements) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Easel get(StudioId id) {
        var active = studios.get(id);
        if (active.studio().kind() != StudioKind.ALLOCATED
                || active.owner() == null
                || active.studio().ownerId() == null) throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
        return new Easel(active, announcements.easel(id));
    }
}
