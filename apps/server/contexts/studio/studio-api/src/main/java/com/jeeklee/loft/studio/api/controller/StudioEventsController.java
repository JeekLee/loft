package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.StudioEventsApi;
import com.jeeklee.loft.studio.api.request.StudioEventRequests;
import com.jeeklee.loft.studio.api.response.StudioEventResponses;
import com.jeeklee.loft.studio.application.service.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioEventsController implements StudioEventsApi {
    private final StudioEventPresentationService studioEventPresentationService;

    @Override
    public StudioEventResponses.Page publicList(@CurrentUserId String callerId) {
        return StudioEventResponses.Page.of(studioEventPresentationService.publicList(callerId, null));
    }

    @Override
    public StudioEventResponses.Page studioList(@CurrentUserId String callerId, String studioId) {
        return StudioEventResponses.Page.of(studioEventPresentationService.publicList(callerId, studioId));
    }

    @Override
    public Object one(@CurrentUserId String callerId, String id) {
        var result = studioEventPresentationService.one(callerId, id);
        if (result.takenDown()) return new StudioEventResponses.TakenDown(id, "CANCELLED", true);
        return StudioEventResponses.Item.of(Objects.requireNonNull(result.item()));
    }

    @Override
    public StudioEventResponses.Page mine(@CurrentUserId String callerId) {
        return StudioEventResponses.Page.of(studioEventPresentationService.owner(callerId, false));
    }

    @Override
    public StudioEventResponses.Page myPast(@CurrentUserId String callerId) {
        return StudioEventResponses.Page.of(studioEventPresentationService.owner(callerId, true));
    }

    @Override
    public StudioEventResponses.Created createMine(@CurrentUserId String callerId, StudioEventRequests.Form body) {
        var result = studioEventPresentationService.create(callerId, null, false, body.form());
        return new StudioEventResponses.Created(StudioEventResponses.Item.of(result.item()), result.invitedCount());
    }

    @Override
    public StudioEventResponses.Item editMine(
            @CurrentUserId String callerId, String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(studioEventPresentationService.edit(callerId, id, false, body.form()));
    }

    @Override
    public StudioEventResponses.Item cancelMine(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                studioEventPresentationService.cancel(callerId, id, false, body.expected()));
    }

    @Override
    public StudioEventResponses.Item endMine(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventPresentationService.end(callerId, id, false, body.expected()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Venues venues(@CurrentUserId String callerId) {
        return StudioEventResponses.Venues.of(studioEventPresentationService.venues(callerId));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Page adminList(@CurrentUserId String callerId, String venue) {
        return StudioEventResponses.Page.of(studioEventPresentationService.admin(callerId, venue, false));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Page adminPast(@CurrentUserId String callerId, String venue) {
        return StudioEventResponses.Page.of(studioEventPresentationService.admin(callerId, venue, true));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Created createAdmin(
            @CurrentUserId String callerId, String venue, StudioEventRequests.Form body) {
        var result = studioEventPresentationService.create(callerId, venue, true, body.form());
        return new StudioEventResponses.Created(StudioEventResponses.Item.of(result.item()), result.invitedCount());
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item editAdmin(
            @CurrentUserId String callerId, String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(studioEventPresentationService.edit(callerId, id, true, body.form()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item cancelAdmin(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventPresentationService.cancel(callerId, id, true, body.expected()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item endAdmin(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventPresentationService.end(callerId, id, true, body.expected()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Page moderation(@CurrentUserId String callerId, String studioId) {
        return StudioEventResponses.Page.of(studioEventPresentationService.moderation(callerId, studioId));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item takedown(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventPresentationService.takeDown(callerId, id, body.expected()));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public Map<String, Long> counts(@CurrentUserId String callerId) {
        return studioEventPresentationService.counts(callerId);
    }
}
