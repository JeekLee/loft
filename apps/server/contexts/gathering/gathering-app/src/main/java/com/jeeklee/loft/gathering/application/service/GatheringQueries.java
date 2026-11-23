package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;
import com.jeeklee.loft.gathering.domain.model.gathering.HallVenue;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioVenue;

import com.jeeklee.loft.gathering.application.dao.GatheringDao;
import com.jeeklee.loft.gathering.application.port.*;
import com.jeeklee.loft.gathering.domain.exception.GatheringErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GatheringQueries {
    private final GatheringDao dao;
    private final GatheringVenues venues;
    private final GatheringFriends friends;
    private final GatheringService service;
    private final Clock clock;

    public GatheringQueries(
            GatheringDao dao,
            GatheringVenues venues,
            GatheringFriends friends,
            GatheringService service,
            @org.springframework.beans.factory.annotation.Qualifier("gatheringClock") Clock clock) {
        this.dao = dao;
        this.venues = venues;
        this.friends = friends;
        this.service = service;
        this.clock = clock;
    }

    public record Page(
            List<GatheringItem> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt,
            @Nullable Integer scheduledCount,
            @Nullable Integer maxScheduled,
            @Nullable Integer pastCount,
            @Nullable Integer friendCount) {}

    public record VenueCount(String venue, long liveCount, long scheduledCount) {}

    public Page publicList(UUID user, @Nullable String studio) {
        var now = clock.instant();
        var visible = studio == null ? dao.visible(now) : dao.visibleForVenue(studio, now);
        var items = visible.stream()
                .sorted(Comparator.comparingInt((StudioGathering g) -> g.state(now) == GatheringState.LIVE ? 0 : 1)
                        .thenComparing(g -> g.schedule().startsAt())
                        .thenComparing(g -> g.id().value()))
                .toList();
        return page(user, items, false, false, now, null, null);
    }

    public Page owner(UUID user, boolean past) {
        String key = service.ownedVenue(user);
        return managed(user, key, past, false, false);
    }

    public Page admin(UUID user, String key, boolean past) {
        service.requireAdmin(user);
        if (!Set.of("hall", "public-1", "public-2").contains(key))
            throw ExceptionCreator.create(GatheringErrorCode.VENUE_NOT_MANAGEABLE);
        return managed(user, key, past, true, false);
    }

    public Page moderation(UUID user, String key) {
        service.requireAdmin(user);
        return managed(user, key, false, true, true);
    }

    private Page managed(UUID user, String key, boolean past, boolean admin, boolean all) {
        var now = clock.instant();
        var retained = dao.venue(key).stream()
                .filter(g -> active(g, now) || !g.finishedAt().isBefore(now.minus(Duration.ofDays(90))))
                .toList();
        var selected = retained.stream()
                .filter(g -> all || active(g, now) != past)
                .sorted(
                        past
                                ? Comparator.comparing(StudioGathering::finishedAt)
                                        .reversed()
                                : Comparator.comparing(g -> g.schedule().startsAt()))
                .toList();
        int pastCount = (int) retained.stream().filter(g -> !active(g, now)).count();
        return page(
                user,
                selected,
                true,
                !admin,
                now,
                pastCount,
                admin ? null : friends.friendsOf(user).size());
    }

    private boolean active(StudioGathering g, Instant now) {
        return g.state(now) == GatheringState.SCHEDULED || g.state(now) == GatheringState.LIVE;
    }

    private Page page(
            UUID user,
            List<StudioGathering> gs,
            boolean privateView,
            boolean owner,
            Instant now,
            @Nullable Integer past,
            @Nullable Integer friendCount) {
        Instant next = gs.stream()
                .flatMap(g -> Stream.of(g.schedule().startsAt(), g.schedule().effectiveEnd()))
                .filter(t -> t.isAfter(now))
                .min(Comparator.naturalOrder())
                .orElse(null);
        return new Page(
                gs.stream().map(g -> item(user, g, privateView, owner, now)).toList(),
                now,
                next,
                privateView
                        ? (int) gs.stream()
                                .filter(g -> g.state(now) == GatheringState.SCHEDULED)
                                .count()
                        : null,
                privateView ? 5 : null,
                past,
                friendCount);
    }

    public StudioGathering get(String id) {
        var now = clock.instant();
        return dao.find(id)
                .filter(g -> active(g, now) || !g.finishedAt().isBefore(now.minus(Duration.ofDays(90))))
                .orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.NOT_FOUND));
    }

    public GatheringItem item(UUID user, StudioGathering g, boolean privateView, boolean owner, Instant now) {
        GatheringItem.VenueItem venue;
        if (g.venue() instanceof HallVenue) venue = new GatheringItem.VenueItem("HALL", null, null, null, null, null);
        else {
            var s = venues.recorded(g.venue().key())
                    .orElseThrow(() -> ExceptionCreator.create(GatheringErrorCode.NOT_FOUND));
            venue = new GatheringItem.VenueItem("STUDIO", s.id(), s.kind(), s.floor(), s.slot(), s.name());
        }
        return new GatheringItem(
                g.id().value(),
                venue,
                g.ownerId() != null && friends.areFriends(user, g.ownerId().value()),
                g.kind(),
                g.title().value(),
                g.description().value(),
                g.schedule().startsAt(),
                g.schedule().effectiveEnd(),
                g.schedule().endsAt(),
                g.state(now),
                g.cancelReason(),
                privateView ? g.invitedCount() : null,
                owner ? g.notifyFriends() : null,
                g.version());
    }

    public GatheringItem mutation(UUID user, StudioGathering g, boolean owner) {
        return item(user, g, true, owner, clock.instant());
    }

    public record Venues(
            List<VenueCount> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt) {}

    public Venues venues(UUID user) {
        service.requireAdmin(user);
        var now = clock.instant();
        List<StudioGathering> all = new ArrayList<>();
        var items = List.of("hall", "public-1", "public-2").stream()
                .map(key -> {
                    var gs = dao.venue(key);
                    all.addAll(gs);
                    return new VenueCount(
                            key,
                            gs.stream()
                                    .filter(g -> g.state(now) == GatheringState.LIVE)
                                    .count(),
                            gs.stream()
                                    .filter(g -> g.state(now) == GatheringState.SCHEDULED)
                                    .count());
                })
                .toList();
        var next = all.stream()
                .filter(g -> active(g, now))
                .flatMap(g -> Stream.of(g.schedule().startsAt(), g.schedule().effectiveEnd()))
                .filter(t -> t.isAfter(now))
                .min(Comparator.naturalOrder())
                .orElse(null);
        return new Venues(items, now, next);
    }

    public Map<String, Long> counts(UUID user) {
        service.requireAdmin(user);
        Map<String, Long> counts = new TreeMap<>();
        for (var g : dao.visible(clock.instant()))
            if (g.venue() instanceof StudioVenue) counts.merge(g.venue().key(), 1L, Long::sum);
        return counts;
    }

    public Instant now() {
        return clock.instant();
    }
}
