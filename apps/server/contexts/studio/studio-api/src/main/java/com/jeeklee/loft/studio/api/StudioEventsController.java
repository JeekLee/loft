package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "loft.features.studio-events", havingValue = "true")
public class StudioEventsController implements StudioEventsApi {
    private final StudioEventService service;
    private final StudioEventCreation creation;
    private final StudioEventQueries queries;
    private final HttpServletRequest request;

    public StudioEventsController(
            StudioEventService service,
            StudioEventCreation creation,
            StudioEventQueries queries,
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
    public StudioEventResponses.Page publicList() {
        return StudioEventResponses.Page.of(queries.publicList(me(), null));
    }

    @Override
    public StudioEventResponses.Page studioList(String studioId) {
        return StudioEventResponses.Page.of(queries.publicList(me(), studioId));
    }

    @Override
    public Object one(String id) {
        var g = queries.get(id);
        if (g.cancelReason() == CancelReason.TAKEDOWN)
            return new StudioEventResponses.TakenDown(id, StudioEventState.CANCELLED, true);
        return StudioEventResponses.Item.of(queries.item(me(), g, false, false, queries.now()));
    }

    @Override
    public StudioEventResponses.Page mine() {
        return StudioEventResponses.Page.of(queries.owner(me(), false));
    }

    @Override
    public StudioEventResponses.Page myPast() {
        return StudioEventResponses.Page.of(queries.owner(me(), true));
    }

    @Override
    public StudioEventResponses.Created createMine(StudioEventRequests.Form body) {
        var user = me();
        var g = creation.create(user, service.ownedVenue(user), false, body.command(true));
        return new StudioEventResponses.Created(
                StudioEventResponses.Item.of(queries.mutation(user, g, true)), g.invitedCount());
    }

    @Override
    public StudioEventResponses.Item editMine(String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(queries.mutation(
                me(), service.edit(me(), id, false, body.command(false), body.expectedVersion()), true));
    }

    @Override
    public StudioEventResponses.Item cancelMine(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                queries.mutation(me(), service.cancel(me(), id, false, body.expected()), true));
    }

    @Override
    public StudioEventResponses.Item endMine(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                queries.mutation(me(), service.end(me(), id, false, body.expected()), true));
    }

    @Override
    public StudioEventResponses.Venues venues() {
        return StudioEventResponses.Venues.of(queries.venues(me()));
    }

    @Override
    public StudioEventResponses.Page adminList(String venue) {
        return StudioEventResponses.Page.of(queries.admin(me(), venue, false));
    }

    @Override
    public StudioEventResponses.Page adminPast(String venue) {
        return StudioEventResponses.Page.of(queries.admin(me(), venue, true));
    }

    @Override
    public StudioEventResponses.Created createAdmin(String venue, StudioEventRequests.Form body) {
        var user = me();
        var g = creation.create(user, venue, true, body.command(true));
        return new StudioEventResponses.Created(
                StudioEventResponses.Item.of(queries.mutation(user, g, false)), g.invitedCount());
    }

    @Override
    public StudioEventResponses.Item editAdmin(String id, StudioEventRequests.Form body) {
        return StudioEventResponses.Item.of(queries.mutation(
                me(), service.edit(me(), id, true, body.command(false), body.expectedVersion()), false));
    }

    @Override
    public StudioEventResponses.Item cancelAdmin(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                queries.mutation(me(), service.cancel(me(), id, true, body.expected()), false));
    }

    @Override
    public StudioEventResponses.Item endAdmin(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(
                queries.mutation(me(), service.end(me(), id, true, body.expected()), false));
    }

    @Override
    public StudioEventResponses.Page moderation(String studioId) {
        return StudioEventResponses.Page.of(queries.moderation(me(), studioId));
    }

    @Override
    public StudioEventResponses.Item takedown(String id, StudioEventRequests.Version body) {
        return StudioEventResponses.Item.of(queries.mutation(me(), service.takeDown(me(), id, body.expected()), false));
    }

    @Override
    public Map<String, Long> counts() {
        return queries.counts(me());
    }
}
