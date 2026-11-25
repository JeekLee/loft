package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Composes event use cases while keeping aggregate values inside the application. */
@Service
@RequiredArgsConstructor
public class StudioEventPresentationService {
    private final StudioEventService studioEventService;
    private final StudioEventCreation studioEventCreation;
    private final StudioEventQueries studioEventQueries;

    public StudioEventQueries.Page publicList(String user, @Nullable String studio) {
        return studioEventQueries.publicList(UUID.fromString(user), studio);
    }

    public StudioEventQueries.Page owner(String user, boolean past) {
        return studioEventQueries.owner(UUID.fromString(user), past);
    }

    public StudioEventQueries.Page admin(String user, String venue, boolean past) {
        return studioEventQueries.admin(UUID.fromString(user), venue, past);
    }

    public StudioEventQueries.Page moderation(String user, String studio) {
        return studioEventQueries.moderation(UUID.fromString(user), studio);
    }

    public StudioEventQueries.Venues venues(String user) {
        return studioEventQueries.venues(UUID.fromString(user));
    }

    public Map<String, Long> counts(String user) {
        return studioEventQueries.counts(UUID.fromString(user));
    }

    public record Detail(boolean takenDown, @Nullable StudioEventItem item) {}

    public record Created(StudioEventItem item, int invitedCount) {}

    public Detail one(String user, String id) {
        var g = studioEventQueries.get(id);
        if (g.cancelReason() == CancelReason.TAKEDOWN) return new Detail(true, null);
        return new Detail(
                false, studioEventQueries.item(UUID.fromString(user), g, false, false, studioEventQueries.now()));
    }

    public Created create(String user, @Nullable String venue, boolean admin, StudioEventForm form) {
        var actor = UUID.fromString(user);
        var g = studioEventCreation.create(
                actor,
                admin ? Objects.requireNonNull(venue) : studioEventService.ownedVenue(actor),
                admin,
                form.command(true));
        return new Created(studioEventQueries.mutation(actor, g, !admin), g.invitedCount());
    }

    public StudioEventItem edit(String user, String id, boolean admin, StudioEventForm form) {
        var actor = UUID.fromString(user);
        return studioEventQueries.mutation(
                actor, studioEventService.edit(actor, id, admin, form.command(false), form.expectedVersion()), !admin);
    }

    public StudioEventItem cancel(String user, String id, boolean admin, int version) {
        var actor = UUID.fromString(user);
        return studioEventQueries.mutation(actor, studioEventService.cancel(actor, id, admin, version), !admin);
    }

    public StudioEventItem end(String user, String id, boolean admin, int version) {
        var actor = UUID.fromString(user);
        return studioEventQueries.mutation(actor, studioEventService.end(actor, id, admin, version), !admin);
    }

    public StudioEventItem takeDown(String user, String id, int version) {
        var actor = UUID.fromString(user);
        return studioEventQueries.mutation(actor, studioEventService.takeDown(actor, id, version), false);
    }
}
