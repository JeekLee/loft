package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.StudioAnnouncementApi;
import com.jeeklee.loft.studio.application.dto.AnnouncementData;
import com.jeeklee.loft.studio.application.dto.AnnouncementForm;
import com.jeeklee.loft.studio.application.service.StudioAnnouncementPresentationService;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioAnnouncementController implements StudioAnnouncementApi {
    private final StudioAnnouncementPresentationService studioAnnouncementPresentationService;

    @Override
    public AnnouncementManagement myAnnouncementList(@CurrentUserId String callerId) {
        var result = studioAnnouncementPresentationService.listAnnouncements(callerId);
        return new AnnouncementManagement(
                result.items().stream().map(StudioAnnouncementController::item).toList(),
                result.ended().stream().map(StudioAnnouncementController::item).toList());
    }

    @Override
    public AnnouncementItem myAnnouncementCreate(@CurrentUserId String callerId, AnnouncementCreateRequest request) {
        return item(studioAnnouncementPresentationService.createAnnouncement(
                callerId,
                new AnnouncementForm(
                        request.title(), request.body(), request.startDate(), request.endDate(), request.pinned())));
    }

    @Override
    public AnnouncementItem myAnnouncementEdit(
            @CurrentUserId String callerId, String id, AnnouncementEditRequest request) {
        return item(studioAnnouncementPresentationService.editAnnouncement(
                callerId,
                id,
                new AnnouncementForm(
                        request.title(), request.body(), request.startDate(), request.endDate(), request.pinned()),
                request.version()));
    }

    @Override
    public AnnouncementItem myAnnouncementTakeDown(
            @CurrentUserId String callerId, String id, AnnouncementVersionRequest request) {
        return item(studioAnnouncementPresentationService.takeDownAnnouncement(callerId, id, request.version()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementManagement adminAnnouncementList(@CurrentUserId String callerId, String studioId) {
        var result = studioAnnouncementPresentationService.listAdminAnnouncements(callerId, studioId);
        return new AnnouncementManagement(
                result.items().stream().map(StudioAnnouncementController::item).toList(),
                result.ended().stream().map(StudioAnnouncementController::item).toList());
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementItem adminAnnouncementCreate(
            @CurrentUserId String callerId, String studioId, AnnouncementCreateRequest request) {
        return item(studioAnnouncementPresentationService.createAdminAnnouncement(
                callerId,
                studioId,
                new AnnouncementForm(
                        request.title(), request.body(), request.startDate(), request.endDate(), request.pinned())));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementItem adminAnnouncementEdit(
            @CurrentUserId String callerId, String studioId, String id, AnnouncementEditRequest request) {
        return item(studioAnnouncementPresentationService.editAdminAnnouncement(
                callerId,
                studioId,
                id,
                new AnnouncementForm(
                        request.title(), request.body(), request.startDate(), request.endDate(), request.pinned()),
                request.version()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementItem adminAnnouncementTakeDown(
            @CurrentUserId String callerId, String studioId, String id, AnnouncementVersionRequest request) {
        return item(studioAnnouncementPresentationService.takeDownAdminAnnouncement(
                callerId, studioId, id, request.version()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public List<AnnouncementSummary> adminAnnouncementSummaries(@CurrentUserId String callerId) {
        return studioAnnouncementPresentationService.announcementSummaries(callerId).stream()
                .map(s -> new AnnouncementSummary(s.studioId(), s.name(), s.activeCount()))
                .toList();
    }

    @Override
    public AnnouncementVisitor studioAnnouncements(@CurrentUserId String callerId, String studioId) {
        var request = ((org.springframework.web.context.request.ServletRequestAttributes)
                        org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes())
                .getRequest();
        boolean admin = request.isUserInRole("ADMIN");
        var result = studioAnnouncementPresentationService.visibleAnnouncements(callerId, admin, studioId);
        return new AnnouncementVisitor(
                result.revision(),
                result.items().stream().map(StudioAnnouncementController::item).toList(),
                result.nextChangeAt());
    }

    static AnnouncementItem item(AnnouncementData a) {
        return new AnnouncementItem(
                a.id(),
                a.title(),
                a.body(),
                a.startDate(),
                a.endDate(),
                a.pinned(),
                a.version(),
                a.state(),
                a.endedAt());
    }
}
