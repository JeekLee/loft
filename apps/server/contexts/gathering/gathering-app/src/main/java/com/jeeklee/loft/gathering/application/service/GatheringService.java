package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.common.MemberId;
import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringSchedule;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;
import com.jeeklee.loft.gathering.domain.model.gathering.HallVenue;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioVenue;
import com.jeeklee.loft.gathering.domain.model.gathering.Venue;

import com.jeeklee.loft.gathering.application.port.*;
import com.jeeklee.loft.gathering.application.repository.GatheringRepository;
import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.shared.exception.*;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional
public class GatheringService {
    private final GatheringRepository gatherings;
    private final GatheringVenues venues;
    private final GatheringMembers members;
    private final GatheringChanges changes;
    private final GatheringInvitationRedactor redactor;
    private final GatheringIds ids;
    private final Clock clock;
    private boolean messagesEnabled;

    @org.springframework.beans.factory.annotation.Autowired
    public void invitationFlag(
            @org.springframework.beans.factory.annotation.Value("${loft.features.messages:false}") boolean enabled) {
        this.messagesEnabled = enabled;
    }

    public GatheringService(
            GatheringRepository gatherings,
            GatheringVenues venues,
            GatheringMembers members,
            GatheringChanges changes,
            GatheringInvitationRedactor redactor,
            GatheringIds ids,
            @org.springframework.beans.factory.annotation.Qualifier("gatheringClock") Clock clock) {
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
        return venues.owned(actor)
                .map(GatheringVenues.Studio::id)
                .orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.VENUE_NOT_MANAGEABLE));
    }

    @Transactional(readOnly = true)
    public void requireAdmin(UUID actor) {
        if (!members.isAdmin(actor)) throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
    }

    private Venue venue(String key) {
        return key.equals("hall") ? new HallVenue() : new StudioVenue(key);
    }

    private void authorize(UUID actor, String key, boolean admin) {
        if (admin) {
            requireAdmin(actor);
            if (!Set.of("hall", "public-1", "public-2").contains(key))
                throw ExceptionCreator.create(GatheringErrorCode.VENUE_NOT_MANAGEABLE);
            if (!key.equals("hall")
                    && venues.recorded(key)
                            .filter(s -> s.active() && s.kind().equals("PUBLIC"))
                            .isEmpty()) throw ExceptionCreator.create(GatheringErrorCode.VENUE_NOT_MANAGEABLE);
        } else if (!members.exists(actor) || !ownedVenue(actor).equals(key))
            throw ExceptionCreator.create(GatheringErrorCode.NOT_ALLOWED);
    }

    public StudioGathering create(UUID actor, String key, boolean admin, GatheringCommand command) {
        return createResult(actor, key, admin, command).gathering();
    }

    public record Created(StudioGathering gathering, boolean fresh) {}

    public Created createResult(UUID actor, String key, boolean admin, GatheringCommand command) {
        // The client lock also serialises a reused clientId across two venues.
        gatherings.lock("client:" + actor + ":" + command.clientId());
        if (!admin) gatherings.lock("owner:" + actor);
        gatherings.lock(key);
        authorize(actor, key, admin);
        var previous = gatherings.byClient(actor, command.clientId());
        if (previous.isPresent()) {
            var old = previous.orElseThrow();
            if (!old.venue().key().equals(key)) throw ExceptionCreator.create(GatheringErrorCode.INVALID_REQUEST);
            return new Created(old, false);
        }
        var now = clock.instant();
        var gathering = StudioGathering.create(
                ids.gathering(ids.next()),
                venue(key),
                admin ? null : actor,
                actor,
                command.kind(),
                command.title(),
                command.description(),
                GatheringSchedule.form(command.date(), command.start(), command.end()),
                !admin && messagesEnabled && command.notifyFriends(),
                command.clientId(),
                now);
        checkSchedule(gathering, now);
        var saved = gatherings.save(gathering);
        changes.changed();
        return new Created(saved, true);
    }

    private StudioGathering locked(UUID actor, String id, boolean admin) {
        if (!admin) gatherings.lock("owner:" + actor);
        var before = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.NOT_FOUND));
        gatherings.lock(before.venue().key());
        var g = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.NOT_FOUND));
        authorize(actor, g.venue().key(), admin);
        return g;
    }

    public StudioGathering edit(UUID actor, String id, boolean admin, GatheringCommand command, int version) {
        var g = locked(actor, id, admin);
        var now = clock.instant();
        var next = g.edit(
                command.kind(),
                command.title(),
                command.description(),
                GatheringSchedule.form(command.date(), command.start(), command.end()),
                version,
                now);
        checkSchedule(next, now);
        var saved = gatherings.save(next);
        changes.changed();
        return saved;
    }

    public StudioGathering cancel(UUID actor, String id, boolean admin, int version) {
        var g = locked(actor, id, admin);
        return save(g.cancel(admin ? CancelReason.ADMIN : CancelReason.OWNER, version, clock.instant()));
    }

    public StudioGathering end(UUID actor, String id, boolean admin, int version) {
        return save(locked(actor, id, admin).endEarly(version, clock.instant()));
    }

    public StudioGathering takeDown(UUID actor, String id, int version) {
        requireAdmin(actor);
        var g = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.NOT_FOUND));
        gatherings.lock(g.venue().key());
        requireAdmin(actor);
        g = gatherings.find(id).orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.NOT_FOUND));
        var saved = save(g.cancel(CancelReason.TAKEDOWN, version, clock.instant()));
        redactor.redact(id);
        return saved;
    }

    private StudioGathering save(StudioGathering g) {
        var saved = gatherings.save(g);
        changes.changed();
        return saved;
    }

    private void checkSchedule(StudioGathering candidate, Instant now) {
        var others = gatherings.venue(candidate.venue().key()).stream()
                .filter(g -> !g.id().equals(candidate.id()))
                .toList();
        if (candidate.state(now) == GatheringState.SCHEDULED
                && others.stream()
                                .filter(g -> g.state(now) == GatheringState.SCHEDULED)
                                .count()
                        >= 5) throw ExceptionCreator.create(GatheringErrorCode.CAP);
        if (others.stream()
                .anyMatch(g -> g.cancelledAt() == null && g.schedule().overlaps(candidate.schedule())))
            throw ExceptionCreator.create(GatheringErrorCode.OVERLAP);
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
            if ((owner == null || new MemberId(owner).equals(g.ownerId()))
                    && (state == GatheringState.SCHEDULED || state == GatheringState.LIVE))
                save(g.cancel(reason, g.version(), now));
        }
    }

    @Transactional(readOnly = true)
    public Optional<String> studioToVisit(String id) {
        return gatherings
                .find(id)
                .filter(g -> g.state(clock.instant()) == GatheringState.LIVE)
                .filter(g -> g.venue() instanceof StudioVenue)
                .map(g -> g.venue().key());
    }
}
