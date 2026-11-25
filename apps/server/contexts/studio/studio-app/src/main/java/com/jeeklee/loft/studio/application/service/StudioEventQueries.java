package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dao.StudioEventDao;
import com.jeeklee.loft.studio.application.dto.StudioEventItem;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class StudioEventQueries {
    private final StudioEventDao studioEventDao;
    private final StudioQueries studioQueries;
    private final StudioEventFriends studioEventFriends;
    private final StudioEventService studioEventService;

    @org.springframework.beans.factory.annotation.Qualifier("studioEventClock")
    private final Clock clock;

    public record Page(
            List<StudioEventItem> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt,
            @Nullable Integer scheduledCount,
            @Nullable Integer maxScheduled,
            @Nullable Integer pastCount,
            @Nullable Integer friendCount) {}

    public record VenueCount(String venue, long liveCount, long scheduledCount) {}

    public Page publicList(UUID user, @Nullable String studio) {
        var now = clock.instant();
        var visible = studio == null ? studioEventDao.visible(now) : studioEventDao.visibleForVenue(studio, now);
        var items = visible.stream()
                .sorted(Comparator.comparingInt((StudioEvent g) -> g.state(now) == StudioEventState.LIVE ? 0 : 1)
                        .thenComparing(g -> g.schedule().startsAt())
                        .thenComparing(g -> g.id().value()))
                .toList();
        return page(user, items, false, false, now, null, null);
    }

    public Page owner(UUID user, boolean past) {
        String key = studioEventService.ownedVenue(user);
        return managed(user, key, past, false, false);
    }

    public Page admin(UUID user, String key, boolean past) {
        studioEventService.requireAdmin(user);
        if (!studioEventService.publicVenueKeys().contains(key))
            throw ExceptionCreator.create(StudioEventErrorCode.VENUE_NOT_MANAGEABLE);
        return managed(user, key, past, true, false);
    }

    public Page moderation(UUID user, String key) {
        studioEventService.requireAdmin(user);
        return managed(user, key, false, true, true);
    }

    private Page managed(UUID user, String key, boolean past, boolean admin, boolean all) {
        var now = clock.instant();
        var retained = studioEventDao.venue(key).stream()
                .filter(g -> active(g, now) || !g.finishedAt().isBefore(now.minus(Duration.ofDays(90))))
                .toList();
        var selected = retained.stream()
                .filter(g -> all || active(g, now) != past)
                .sorted(
                        past
                                ? Comparator.comparing(StudioEvent::finishedAt).reversed()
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
                admin ? null : studioEventFriends.friendsOf(user).size());
    }

    private boolean active(StudioEvent g, Instant now) {
        return g.state(now) == StudioEventState.SCHEDULED || g.state(now) == StudioEventState.LIVE;
    }

    private Page page(
            UUID user,
            List<StudioEvent> gs,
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
                                .filter(g -> g.state(now) == StudioEventState.SCHEDULED)
                                .count()
                        : null,
                privateView ? 5 : null,
                past,
                friendCount);
    }

    public StudioEvent get(String id) {
        var now = clock.instant();
        return studioEventDao
                .find(id)
                .filter(g -> active(g, now) || !g.finishedAt().isBefore(now.minus(Duration.ofDays(90))))
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
    }

    public StudioEventItem item(UUID user, StudioEvent g, boolean privateView, boolean owner, Instant now) {
        var s = studioQueries
                .recorded(new com.jeeklee.loft.studio.domain.model.studio.StudioId(
                        g.venue().key()))
                .orElseThrow(() -> ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND));
        var venue = new StudioEventItem.VenueItem(
                "STUDIO",
                s.studioId().value(),
                s.kind().name(),
                s.location().floor().value(),
                s.location().slot().value(),
                s.name().value());
        return new StudioEventItem(
                g.id().value(),
                venue,
                g.ownerId() != null
                        && studioEventFriends.areFriends(
                                user, UUID.fromString(g.ownerId().value())),
                g.kind().name(),
                g.title().value(),
                g.description().value(),
                g.schedule().startsAt(),
                g.schedule().effectiveEnd(),
                g.schedule().endsAt(),
                g.state(now).name(),
                g.cancelReason() == null ? null : g.cancelReason().name(),
                privateView ? g.invitedCount() : null,
                owner ? g.notifyFriends() : null,
                g.version());
    }

    public StudioEventItem mutation(UUID user, StudioEvent g, boolean owner) {
        return item(user, g, true, owner, clock.instant());
    }

    public record Venues(
            List<VenueCount> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt) {}

    public Venues venues(UUID user) {
        studioEventService.requireAdmin(user);
        var now = clock.instant();
        List<StudioEvent> all = new ArrayList<>();
        var items = studioEventService.publicVenueKeys().stream()
                .map(key -> {
                    var gs = studioEventDao.venue(key);
                    all.addAll(gs);
                    return new VenueCount(
                            key,
                            gs.stream()
                                    .filter(g -> g.state(now) == StudioEventState.LIVE)
                                    .count(),
                            gs.stream()
                                    .filter(g -> g.state(now) == StudioEventState.SCHEDULED)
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
        studioEventService.requireAdmin(user);
        Map<String, Long> counts = new TreeMap<>();
        for (var g : studioEventDao.visible(clock.instant()))
            counts.merge(g.venue().key(), 1L, Long::sum);
        return counts;
    }

    public Instant now() {
        return clock.instant();
    }
}
