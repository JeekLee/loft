package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventSchedule;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import com.jeeklee.loft.studio.domain.model.event.StudioVenue;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional
@RequiredArgsConstructor
public class StudioEventService {
    private final StudioEventRepository studioEventRepository;
    private final StudioQueries studioQueries;
    private final StudioMembers studioMembers;
    private final StudioEventChanges studioEventChanges;
    private final StudioEventInvitationRedactor studioEventInvitationRedactor;
    private final StudioEventIds studioEventIds;

    @org.springframework.beans.factory.annotation.Qualifier("studioEventClock")
    private final Clock clock;

    @Transactional(readOnly = true)
    public String ownedVenue(UUID actor) {
        return studioQueries
                .ownedActive(new MemberId(actor.toString()))
                .map(s -> s.studioId().value())
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.VENUE_NOT_MANAGEABLE));
    }

    @Transactional(readOnly = true)
    public void requireAdmin(UUID actor) {
        if (!studioMembers.isAdmin(new MemberId(actor.toString())))
            throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
    }

    public List<String> publicVenueKeys() {
        return studioQueries.directory().stream()
                .filter(s -> s.kind() == com.jeeklee.loft.studio.domain.model.studio.StudioKind.PUBLIC)
                .map(s -> s.studioId().value())
                .toList();
    }

    private StudioVenue venue(String key) {
        return new StudioVenue(key);
    }

    private void authorize(UUID actor, String key, boolean admin) {
        if (admin) {
            requireAdmin(actor);
            if (!publicVenueKeys().contains(key))
                throw ExceptionCreator.create(StudioEventErrorCode.VENUE_NOT_MANAGEABLE);
            if (studioQueries
                    .active(new com.jeeklee.loft.studio.domain.model.studio.StudioId(key))
                    .filter(s -> s.kind() == com.jeeklee.loft.studio.domain.model.studio.StudioKind.PUBLIC)
                    .isEmpty()) throw ExceptionCreator.create(StudioEventErrorCode.VENUE_NOT_MANAGEABLE);
        } else if (!studioMembers.onboarded(new MemberId(actor.toString()))
                || !ownedVenue(actor).equals(key)) throw ExceptionCreator.create(StudioEventErrorCode.NOT_ALLOWED);
    }

    public StudioEvent create(UUID actor, String key, boolean admin, StudioEventCommand command) {
        return createResult(actor, key, admin, command).gathering();
    }

    public record Created(StudioEvent gathering, boolean fresh) {}

    public Created createResult(UUID actor, String key, boolean admin, StudioEventCommand command) {
        // The client lock also serialises a reused clientId across two venues.
        studioEventRepository.lock("client:" + actor + ":" + command.clientId());
        if (!admin) studioEventRepository.lock("owner:" + actor);
        studioEventRepository.lock(key);
        authorize(actor, key, admin);
        var previous = studioEventRepository.byClient(actor, command.clientId());
        if (previous.isPresent()) {
            var old = previous.orElseThrow();
            if (!old.venue().key().equals(key)) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
            return new Created(old, false);
        }
        var now = clock.instant();
        var gathering = StudioEvent.create(
                studioEventIds.gathering(studioEventIds.next()),
                venue(key),
                admin ? null : actor,
                actor,
                command.kind(),
                command.title(),
                command.description(),
                StudioEventSchedule.form(command.date(), command.start(), command.end()),
                !admin && command.notifyFriends(),
                command.clientId(),
                now);
        checkSchedule(gathering, now);
        var saved = studioEventRepository.save(gathering);
        studioEventChanges.changed();
        return new Created(saved, true);
    }

    private StudioEvent locked(UUID actor, String id, boolean admin) {
        if (!admin) studioEventRepository.lock("owner:" + actor);
        var before = studioEventRepository
                .find(id)
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        studioEventRepository.lock(before.venue().key());
        var g = studioEventRepository
                .find(id)
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        authorize(actor, g.venue().key(), admin);
        return g;
    }

    public StudioEvent edit(UUID actor, String id, boolean admin, StudioEventCommand command, int version) {
        var g = locked(actor, id, admin);
        var now = clock.instant();
        var next = g.edit(
                command.kind(),
                command.title(),
                command.description(),
                StudioEventSchedule.form(command.date(), command.start(), command.end()),
                version,
                now);
        checkSchedule(next, now);
        var saved = studioEventRepository.save(next);
        studioEventChanges.changed();
        return saved;
    }

    public StudioEvent cancel(UUID actor, String id, boolean admin, int version) {
        var g = locked(actor, id, admin);
        return save(g.cancel(admin ? CancelReason.ADMIN : CancelReason.OWNER, version, clock.instant()));
    }

    public StudioEvent end(UUID actor, String id, boolean admin, int version) {
        return save(locked(actor, id, admin).endEarly(version, clock.instant()));
    }

    public StudioEvent takeDown(UUID actor, String id, int version) {
        requireAdmin(actor);
        var g = studioEventRepository
                .find(id)
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        studioEventRepository.lock(g.venue().key());
        requireAdmin(actor);
        g = studioEventRepository.find(id).orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        var saved = save(g.cancel(CancelReason.TAKEDOWN, version, clock.instant()));
        studioEventInvitationRedactor.redact(id);
        return saved;
    }

    private StudioEvent save(StudioEvent g) {
        var saved = studioEventRepository.save(g);
        studioEventChanges.changed();
        return saved;
    }

    private void checkSchedule(StudioEvent candidate, Instant now) {
        var others = studioEventRepository.venue(candidate.venue().key()).stream()
                .filter(g -> !g.id().equals(candidate.id()))
                .toList();
        if (candidate.state(now) == StudioEventState.SCHEDULED
                && others.stream()
                                .filter(g -> g.state(now) == StudioEventState.SCHEDULED)
                                .count()
                        >= 5) throw ExceptionCreator.create(StudioEventErrorCode.CAP);
        if (others.stream()
                .anyMatch(g -> g.cancelledAt() == null && g.schedule().overlaps(candidate.schedule())))
            throw ExceptionCreator.create(StudioEventErrorCode.OVERLAP);
    }
    /** INV can attach invitation-card updates to these committed changes later. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void closeStudio(String key) {
        cancelVenue(key, null, CancelReason.STUDIO_CLOSED);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleteOwner(UUID owner) {
        studioEventRepository.lock("owner:" + owner);
        for (String key :
                studioEventRepository.ownerVenues(owner).stream().sorted().toList())
            cancelVenue(key, owner, CancelReason.OWNER_DELETED);
    }

    private void cancelVenue(String key, @Nullable UUID owner, CancelReason reason) {
        studioEventRepository.lock(key);
        var now = clock.instant();
        for (var g : studioEventRepository.venue(key)) {
            var state = g.state(now);
            if ((owner == null || new MemberId(owner.toString()).equals(g.ownerId()))
                    && (state == StudioEventState.SCHEDULED || state == StudioEventState.LIVE))
                save(g.cancel(reason, g.version(), now));
        }
    }

    public static com.jeeklee.loft.studio.application.dto.StudioVisitRefusal unavailableVisit() {
        var error = com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode.NOT_VISITABLE;
        return new com.jeeklee.loft.studio.application.dto.StudioVisitRefusal(
                error.getCode(), error.getMessage(), error.getType().name());
    }

    @Transactional(readOnly = true)
    public Optional<String> studioToVisit(String id) {
        return studioEventRepository
                .find(id)
                .filter(g -> g.state(clock.instant()) == StudioEventState.LIVE)
                .map(g -> g.venue().key());
    }
}
