package com.jeeklee.loft.gathering.api;

import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;

import com.jeeklee.loft.gathering.application.service.*;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "loft.features.studio-events", havingValue = "true")
public class GatheringsController implements GatheringsApi {
    private final GatheringService service;
    private final GatheringCreation creation;
    private final GatheringQueries queries;
    private final HttpServletRequest request;

    public GatheringsController(
            GatheringService service,
            GatheringCreation creation,
            GatheringQueries queries,
            HttpServletRequest request) {
        this.service = service;
        this.creation = creation;
        this.queries = queries;
        this.request = request;
    }

    private UUID me() {
        var p = request.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UUID.fromString(p.getName());
    }

    @Override
    public GatheringResponses.Page publicList() {
        return GatheringResponses.Page.of(queries.publicList(me(), null));
    }

    @Override
    public GatheringResponses.Page studioList(String studioId) {
        return GatheringResponses.Page.of(queries.publicList(me(), studioId));
    }

    @Override
    public Object one(String id) {
        var g = queries.get(id);
        if (g.cancelReason() == CancelReason.TAKEDOWN)
            return new GatheringResponses.TakenDown(id, GatheringState.CANCELLED, true);
        return GatheringResponses.Item.of(queries.item(me(), g, false, false, queries.now()));
    }

    @Override
    public GatheringResponses.Page mine() {
        return GatheringResponses.Page.of(queries.owner(me(), false));
    }

    @Override
    public GatheringResponses.Page myPast() {
        return GatheringResponses.Page.of(queries.owner(me(), true));
    }

    @Override
    public GatheringResponses.Created createMine(GatheringRequests.Form body) {
        var user = me();
        var g = creation.create(user, service.ownedVenue(user), false, body.command(true));
        return new GatheringResponses.Created(
                GatheringResponses.Item.of(queries.mutation(user, g, true)), g.invitedCount());
    }

    @Override
    public GatheringResponses.Item editMine(String id, GatheringRequests.Form body) {
        return GatheringResponses.Item.of(queries.mutation(
                me(), service.edit(me(), id, false, body.command(false), body.expectedVersion()), true));
    }

    @Override
    public GatheringResponses.Item cancelMine(String id, GatheringRequests.Version body) {
        return GatheringResponses.Item.of(
                queries.mutation(me(), service.cancel(me(), id, false, body.expected()), true));
    }

    @Override
    public GatheringResponses.Item endMine(String id, GatheringRequests.Version body) {
        return GatheringResponses.Item.of(queries.mutation(me(), service.end(me(), id, false, body.expected()), true));
    }

    @Override
    public GatheringResponses.Venues venues() {
        return GatheringResponses.Venues.of(queries.venues(me()));
    }

    @Override
    public GatheringResponses.Page adminList(String venue) {
        return GatheringResponses.Page.of(queries.admin(me(), venue, false));
    }

    @Override
    public GatheringResponses.Page adminPast(String venue) {
        return GatheringResponses.Page.of(queries.admin(me(), venue, true));
    }

    @Override
    public GatheringResponses.Created createAdmin(String venue, GatheringRequests.Form body) {
        var user = me();
        var g = creation.create(user, venue, true, body.command(true));
        return new GatheringResponses.Created(
                GatheringResponses.Item.of(queries.mutation(user, g, false)), g.invitedCount());
    }

    @Override
    public GatheringResponses.Item editAdmin(String id, GatheringRequests.Form body) {
        return GatheringResponses.Item.of(queries.mutation(
                me(), service.edit(me(), id, true, body.command(false), body.expectedVersion()), false));
    }

    @Override
    public GatheringResponses.Item cancelAdmin(String id, GatheringRequests.Version body) {
        return GatheringResponses.Item.of(
                queries.mutation(me(), service.cancel(me(), id, true, body.expected()), false));
    }

    @Override
    public GatheringResponses.Item endAdmin(String id, GatheringRequests.Version body) {
        return GatheringResponses.Item.of(queries.mutation(me(), service.end(me(), id, true, body.expected()), false));
    }

    @Override
    public GatheringResponses.Page moderation(String studioId) {
        return GatheringResponses.Page.of(queries.moderation(me(), studioId));
    }

    @Override
    public GatheringResponses.Item takedown(String id, GatheringRequests.Version body) {
        return GatheringResponses.Item.of(queries.mutation(me(), service.takeDown(me(), id, body.expected()), false));
    }

    @Override
    public Map<String, Long> counts() {
        return queries.counts(me());
    }
}
