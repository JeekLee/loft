package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.StudioEventsApi;
import com.jeeklee.loft.studio.api.request.StudioEventRequests;
import com.jeeklee.loft.studio.api.response.StudioEventResponses;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioEventsController implements StudioEventsApi {
    private final StudioEventService studioEventService;
    private final StudioEventCreation studioEventCreation;
    private final StudioEventQueries studioEventQueries;

    private UUID me(String callerId) {
        return UUID.fromString(callerId);
    }

    @Override
    public StudioEventResponses.Page publicList(@CurrentUserId String callerId) {
        return StudioEventResponses.Page.of(studioEventQueries.publicList(me(callerId), null));
    }

    @Override
    public StudioEventResponses.Page studioList(@CurrentUserId String callerId, String studioId) {
        return StudioEventResponses.Page.of(studioEventQueries.publicList(me(callerId), studioId));
    }

    @Override
    public Object one(@CurrentUserId String callerId, String id) {
        var g = studioEventQueries.get(id);
        if (g.cancelReason() == CancelReason.TAKEDOWN)
            return new StudioEventResponses.TakenDown(id, StudioEventState.CANCELLED, true);
        return StudioEventResponses.Item.of(
                studioEventQueries.item(me(callerId), g, false, false, studioEventQueries.now()));
    }

    @Override
    public StudioEventResponses.Page mine(@CurrentUserId String callerId) {
        return StudioEventResponses.Page.of(studioEventQueries.owner(me(callerId), false));
    }

    @Override
    public StudioEventResponses.Page myPast(@CurrentUserId String callerId) {
        return StudioEventResponses.Page.of(studioEventQueries.owner(me(callerId), true));
    }

    @Override
    public StudioEventResponses.Created createMine(@CurrentUserId String callerId, StudioEventRequests.Form body) {
        var user = me(callerId);
        var g = studioEventCreation.create(user, studioEventService.ownedVenue(user), false, body.command(true));
        return new StudioEventResponses.Created(
                StudioEventResponses.Item.of(studioEventQueries.mutation(user, g, true)), g.invitedCount());
    }

    @Override
    public StudioEventResponses.Item editMine(
            @CurrentUserId String callerId, String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId),
                studioEventService.edit(me(callerId), id, false, body.command(false), body.expectedVersion()),
                true));
    }

    @Override
    public StudioEventResponses.Item cancelMine(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId), studioEventService.cancel(me(callerId), id, false, body.expected()), true));
    }

    @Override
    public StudioEventResponses.Item endMine(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId), studioEventService.end(me(callerId), id, false, body.expected()), true));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Venues venues(@CurrentUserId String callerId) {
        return StudioEventResponses.Venues.of(studioEventQueries.venues(me(callerId)));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Page adminList(@CurrentUserId String callerId, String venue) {
        return StudioEventResponses.Page.of(studioEventQueries.admin(me(callerId), venue, false));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Page adminPast(@CurrentUserId String callerId, String venue) {
        return StudioEventResponses.Page.of(studioEventQueries.admin(me(callerId), venue, true));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Created createAdmin(
            @CurrentUserId String callerId, String venue, StudioEventRequests.Form body) {
        var user = me(callerId);
        var g = studioEventCreation.create(user, venue, true, body.command(true));
        return new StudioEventResponses.Created(
                StudioEventResponses.Item.of(studioEventQueries.mutation(user, g, false)), g.invitedCount());
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item editAdmin(
            @CurrentUserId String callerId, String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId),
                studioEventService.edit(me(callerId), id, true, body.command(false), body.expectedVersion()),
                false));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item cancelAdmin(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId), studioEventService.cancel(me(callerId), id, true, body.expected()), false));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item endAdmin(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId), studioEventService.end(me(callerId), id, true, body.expected()), false));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Page moderation(@CurrentUserId String callerId, String studioId) {
        return StudioEventResponses.Page.of(studioEventQueries.moderation(me(callerId), studioId));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public StudioEventResponses.Item takedown(
            @CurrentUserId String callerId, String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(callerId), studioEventService.takeDown(me(callerId), id, body.expected()), false));
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public Map<String, Long> counts(@CurrentUserId String callerId) {
        return studioEventQueries.counts(me(callerId));
    }
}
