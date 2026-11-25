package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.StudioAnnouncementApi;
import com.jeeklee.loft.studio.application.service.StudioAnnouncementService;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioAnnouncementController implements StudioAnnouncementApi {
    private final StudioAnnouncementService studioAnnouncementService;
    private final Clock clock;

    @Override
    public AnnouncementManagement myAnnouncementList(@CurrentUserId String callerId) {
        var result = studioAnnouncementService.list(StudioIds.member(callerId));
        return new AnnouncementManagement(
                result.items().stream().map(this::item).toList(),
                result.ended().stream().map(this::item).toList());
    }

    @Override
    public AnnouncementItem myAnnouncementCreate(@CurrentUserId String callerId, AnnouncementCreateRequest request) {
        return item(studioAnnouncementService.create(
                StudioIds.member(callerId),
                input(request.title(), request.body(), request.startDate(), request.endDate(), request.pinned())));
    }

    @Override
    public AnnouncementItem myAnnouncementEdit(
            @CurrentUserId String callerId, String id, AnnouncementEditRequest request) {
        return item(studioAnnouncementService.edit(
                StudioIds.member(callerId),
                id(id),
                input(request.title(), request.body(), request.startDate(), request.endDate(), request.pinned()),
                version(request.version())));
    }

    @Override
    public AnnouncementItem myAnnouncementTakeDown(
            @CurrentUserId String callerId, String id, AnnouncementVersionRequest request) {
        return item(studioAnnouncementService.takeDown(StudioIds.member(callerId), id(id), version(request.version())));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementManagement adminAnnouncementList(@CurrentUserId String callerId, String studioId) {
        var result = studioAnnouncementService.listAsAdmin(StudioIds.member(callerId), StudioIds.studio(studioId));
        return new AnnouncementManagement(
                result.items().stream().map(this::item).toList(),
                result.ended().stream().map(this::item).toList());
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementItem adminAnnouncementCreate(
            @CurrentUserId String callerId, String studioId, AnnouncementCreateRequest request) {
        return item(studioAnnouncementService.createAsAdmin(
                StudioIds.member(callerId),
                StudioIds.studio(studioId),
                input(request.title(), request.body(), request.startDate(), request.endDate(), request.pinned())));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementItem adminAnnouncementEdit(
            @CurrentUserId String callerId, String studioId, String id, AnnouncementEditRequest request) {
        return item(studioAnnouncementService.editAsAdmin(
                StudioIds.member(callerId),
                StudioIds.studio(studioId),
                id(id),
                input(request.title(), request.body(), request.startDate(), request.endDate(), request.pinned()),
                version(request.version())));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public AnnouncementItem adminAnnouncementTakeDown(
            @CurrentUserId String callerId, String studioId, String id, AnnouncementVersionRequest request) {
        return item(studioAnnouncementService.takeDownAsAdmin(
                StudioIds.member(callerId), StudioIds.studio(studioId), id(id), version(request.version())));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public List<AnnouncementSummary> adminAnnouncementSummaries(@CurrentUserId String callerId) {
        return studioAnnouncementService.summaries(StudioIds.member(callerId)).stream()
                .map(s -> new AnnouncementSummary(s.studioId(), s.name(), s.activeCount()))
                .toList();
    }

    @Override
    public AnnouncementVisitor studioAnnouncements(@CurrentUserId String callerId, String studioId) {
        var request = ((org.springframework.web.context.request.ServletRequestAttributes)
                        org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes())
                .getRequest();
        boolean admin = request.isUserInRole("ADMIN");
        var result = studioAnnouncementService.visitor(StudioIds.member(callerId), admin, StudioIds.studio(studioId));
        return new AnnouncementVisitor(
                result.revision(), result.items().stream().map(this::item).toList(), result.nextChangeAt());
    }

    private AnnouncementItem item(StudioAnnouncement a) {
        return item(a, clock);
    }

    static AnnouncementItem item(StudioAnnouncement a, Clock clock) {
        var state = a.state(clock.instant());
        return new AnnouncementItem(
                a.id().toString(),
                a.title().value(),
                a.body().value(),
                a.startDate(),
                a.endDate(),
                a.pinned(),
                a.version(),
                state.name(),
                state == StudioAnnouncement.State.ENDED ? a.endedAt() : null);
    }

    private static StudioAnnouncementService.Input input(
            @Nullable String title,
            @Nullable String body,
            @Nullable String start,
            @Nullable String end,
            boolean pinned) {
        if (title == null || body == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT);
        if (start == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_PERIOD);
        try {
            return new StudioAnnouncementService.Input(
                    title, body, LocalDate.parse(start), end == null ? null : LocalDate.parse(end), pinned);
        } catch (DateTimeException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_PERIOD, e);
        }
    }

    private static long version(@Nullable Long version) {
        if (version == null) throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_VERSION);
        return version;
    }

    private static UUID id(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_NOT_FOUND, e);
        }
    }
}
