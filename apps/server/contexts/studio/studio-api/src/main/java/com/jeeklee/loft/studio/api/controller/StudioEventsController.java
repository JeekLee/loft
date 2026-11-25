package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.studio.api.api.StudioEventsApi;
import com.jeeklee.loft.studio.api.request.StudioEventRequests;
import com.jeeklee.loft.studio.api.response.StudioEventResponses;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioEventsController implements StudioEventsApi {
    private final StudioEventService studioEventService;
    private final StudioEventCreation studioEventCreation;
    private final StudioEventQueries studioEventQueries;
    private final HttpServletRequest httpServletRequest;

    private UUID me() {
        var p = httpServletRequest.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UUID.fromString(p.getName());
    }

    @Override
    public StudioEventResponses.Page publicList() {
        return StudioEventResponses.Page.of(studioEventQueries.publicList(me(), null));
    }

    @Override
    public StudioEventResponses.Page studioList(String studioId) {
        return StudioEventResponses.Page.of(studioEventQueries.publicList(me(), studioId));
    }

    @Override
    public Object one(String id) {
        var g = studioEventQueries.get(id);
        if (g.cancelReason() == CancelReason.TAKEDOWN)
            return new StudioEventResponses.TakenDown(id, StudioEventState.CANCELLED, true);
        return StudioEventResponses.Item.of(studioEventQueries.item(me(), g, false, false, studioEventQueries.now()));
    }

    @Override
    public StudioEventResponses.Page mine() {
        return StudioEventResponses.Page.of(studioEventQueries.owner(me(), false));
    }

    @Override
    public StudioEventResponses.Page myPast() {
        return StudioEventResponses.Page.of(studioEventQueries.owner(me(), true));
    }

    @Override
    public StudioEventResponses.Created createMine(StudioEventRequests.Form body) {
        var user = me();
        var g = studioEventCreation.create(user, studioEventService.ownedVenue(user), false, body.command(true));
        return new StudioEventResponses.Created(
                StudioEventResponses.Item.of(studioEventQueries.mutation(user, g, true)), g.invitedCount());
    }

    @Override
    public StudioEventResponses.Item editMine(String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(), studioEventService.edit(me(), id, false, body.command(false), body.expectedVersion()), true));
    }

    @Override
    public StudioEventResponses.Item cancelMine(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                studioEventQueries.mutation(me(), studioEventService.cancel(me(), id, false, body.expected()), true));
    }

    @Override
    public StudioEventResponses.Item endMine(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                studioEventQueries.mutation(me(), studioEventService.end(me(), id, false, body.expected()), true));
    }

    @Override
    public StudioEventResponses.Venues venues() {
        return StudioEventResponses.Venues.of(studioEventQueries.venues(me()));
    }

    @Override
    public StudioEventResponses.Page adminList(String venue) {
        return StudioEventResponses.Page.of(studioEventQueries.admin(me(), venue, false));
    }

    @Override
    public StudioEventResponses.Page adminPast(String venue) {
        return StudioEventResponses.Page.of(studioEventQueries.admin(me(), venue, true));
    }

    @Override
    public StudioEventResponses.Created createAdmin(String venue, StudioEventRequests.Form body) {
        var user = me();
        var g = studioEventCreation.create(user, venue, true, body.command(true));
        return new StudioEventResponses.Created(
                StudioEventResponses.Item.of(studioEventQueries.mutation(user, g, false)), g.invitedCount());
    }

    @Override
    public StudioEventResponses.Item editAdmin(String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(studioEventQueries.mutation(
                me(), studioEventService.edit(me(), id, true, body.command(false), body.expectedVersion()), false));
    }

    @Override
    public StudioEventResponses.Item cancelAdmin(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                studioEventQueries.mutation(me(), studioEventService.cancel(me(), id, true, body.expected()), false));
    }

    @Override
    public StudioEventResponses.Item endAdmin(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                studioEventQueries.mutation(me(), studioEventService.end(me(), id, true, body.expected()), false));
    }

    @Override
    public StudioEventResponses.Page moderation(String studioId) {
        return StudioEventResponses.Page.of(studioEventQueries.moderation(me(), studioId));
    }

    @Override
    public StudioEventResponses.Item takedown(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                studioEventQueries.mutation(me(), studioEventService.takeDown(me(), id, body.expected()), false));
    }

    @Override
    public Map<String, Long> counts() {
        return studioEventQueries.counts(me());
    }
}
