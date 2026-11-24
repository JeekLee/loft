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
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional
public class StudioEventService {
    private final StudioEventRepository gatherings;
    private final StudioQueries venues;
    private final StudioMembers members;
    private final StudioEventChanges changes;
    private final StudioEventInvitationRedactor redactor;
    private final StudioEventIds ids;
    private final Clock clock;
    private boolean messagesEnabled;

    @org.springframework.beans.factory.annotation.Autowired
    public void invitationFlag(
            @org.springframework.beans.factory.annotation.Value("${loft.features.messages:false}") boolean enabled) {
        this.messagesEnabled = enabled;
    }

    public StudioEventService(
            StudioEventRepository gatherings,
            StudioQueries venues,
            StudioMembers members,
            StudioEventChanges changes,
            StudioEventInvitationRedactor redactor,
            StudioEventIds ids,
            @org.springframework.beans.factory.annotation.Qualifier("studioEventClock") Clock clock) {
        this.gatherings = gatherings;
        this.venues = venues;
        this.members = members;
        this.changes = changes;
        this.redactor = redactor;
        this.ids = ids;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public String ownedVenue(UUID actor) {
        return venues.ownedActive(new MemberId(actor.toString()))
                .map(s -> s.studioId().value())
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.VENUE_NOT_MANAGEABLE));
    }

    @Transactional(readOnly = true)
    public void requireAdmin(UUID actor) {
        if (!members.isAdmin(new MemberId(actor.toString()))) throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
    }

    public List<String> publicVenueKeys() {
        return venues.directory().stream()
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
            if (venues.active(new com.jeeklee.loft.studio.domain.model.studio.StudioId(key))
                    .filter(s -> s.kind() == com.jeeklee.loft.studio.domain.model.studio.StudioKind.PUBLIC)
                    .isEmpty()) throw ExceptionCreator.create(StudioEventErrorCode.VENUE_NOT_MANAGEABLE);
        } else if (!members.onboarded(new MemberId(actor.toString()))
                || !ownedVenue(actor).equals(key)) throw ExceptionCreator.create(StudioEventErrorCode.NOT_ALLOWED);
    }

    public StudioEvent create(UUID actor, String key, boolean admin, StudioEventCommand command) {
        return createResult(actor, key, admin, command).gathering();
    }

    public record Created(StudioEvent gathering, boolean fresh) {}

    public Created createResult(UUID actor, String key, boolean admin, StudioEventCommand command) {
        // The client lock also serialises a reused clientId across two venues.
        gatherings.lock("client:" + actor + ":" + command.clientId());
        if (!admin) gatherings.lock("owner:" + actor);
        gatherings.lock(key);
        authorize(actor, key, admin);
        var previous = gatherings.byClient(actor, command.clientId());
        if (previous.isPresent()) {
            var old = previous.orElseThrow();
            if (!old.venue().key().equals(key)) throw ExceptionCreator.create(StudioEventErrorCode.INVALID_REQUEST);
            return new Created(old, false);
        }
        var now = clock.instant();
        var gathering = StudioEvent.create(
                ids.gathering(ids.next()),
                venue(key),
                admin ? null : actor,
                actor,
                command.kind(),
                command.title(),
                command.description(),
                StudioEventSchedule.form(command.date(), command.start(), command.end()),
                !admin && messagesEnabled && command.notifyFriends(),
                command.clientId(),
                now);
        checkSchedule(gathering, now);
        var saved = gatherings.save(gathering);
        changes.changed();
        return new Created(saved, true);
    }

    private StudioEvent locked(UUID actor, String id, boolean admin) {
        if (!admin) gatherings.lock("owner:" + actor);
        var before = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        gatherings.lock(before.venue().key());
        var g = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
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
        var saved = gatherings.save(next);
        changes.changed();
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
        var g = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        gatherings.lock(g.venue().key());
        requireAdmin(actor);
        g = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        var saved = save(g.cancel(CancelReason.TAKEDOWN, version, clock.instant()));
        redactor.redact(id);
        return saved;
    }

    private StudioEvent save(StudioEvent g) {
        var saved = gatherings.save(g);
        changes.changed();
        return saved;
    }

    private void checkSchedule(StudioEvent candidate, Instant now) {
        var others = gatherings.venue(candidate.venue().key()).stream()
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
        gatherings.lock("owner:" + owner);
        for (String key : gatherings.ownerVenues(owner).stream().sorted().toList())
            cancelVenue(key, owner, CancelReason.OWNER_DELETED);
    }

    private void cancelVenue(String key, @Nullable UUID owner, CancelReason reason) {
        gatherings.lock(key);
        var now = clock.instant();
        for (var g : gatherings.venue(key)) {
            var state = g.state(now);
            if ((owner == null || new MemberId(owner.toString()).equals(g.ownerId()))
                    && (state == StudioEventState.SCHEDULED || state == StudioEventState.LIVE))
                save(g.cancel(reason, g.version(), now));
        }
    }

    @Transactional(readOnly = true)
    public Optional<String> studioToVisit(String id) {
        return gatherings
                .find(id)
                .filter(g -> g.state(clock.instant()) == StudioEventState.LIVE)
                .map(g -> g.venue().key());
    }
}
