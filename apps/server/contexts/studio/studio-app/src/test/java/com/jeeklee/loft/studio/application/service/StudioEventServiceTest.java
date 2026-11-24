package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.studio.application.dao.StudioEventDao;
import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.application.dto.StudioEventItem;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import com.jeeklee.loft.studio.domain.exception.StudioEventErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;

class StudioEventServiceTest {
    static final UUID OWNER = UUID.randomUUID(), ADMIN = UUID.randomUUID();
    static final String STUDIO = "studio-1";
    static final Instant NOW = Instant.parse("2026-11-19T12:00:00Z");
    final TestClock clock = new TestClock();
    final Memory memory = new Memory();
    final StudioQueries venues = mock(StudioQueries.class);
    final StudioMembers members = mock(StudioMembers.class);
    final StudioEventChanges changes = mock(StudioEventChanges.class);
    final StudioEventInvitationRedactor redactor = mock(StudioEventInvitationRedactor.class);
    final StudioEventFriends friends = mock(StudioEventFriends.class);
    StudioEventService service =
            new StudioEventService(memory, venues, members, changes, redactor, new StudioEventIds(clock), clock, true);

    @BeforeEach
    void setup() {
        when(venues.directory())
                .thenReturn(List.of(
                        view("public-1", "PUBLIC", 1, 1, "공개 작업실 1", null, true),
                        view("public-2", "PUBLIC", 1, 2, "공개 작업실 2", null, true)));
        when(venues.active(any())).thenAnswer(call -> venues.recorded(call.getArgument(0)));
        when(venues.ownedActive(new MemberId(OWNER.toString())))
                .thenReturn(Optional.of(view(STUDIO, "ALLOCATED", 2, 1, "방", OWNER, true)));
        when(venues.ownedActive(new MemberId(ADMIN.toString()))).thenReturn(Optional.empty());
        when(venues.recorded(new com.jeeklee.loft.studio.domain.model.studio.StudioId("public-2")))
                .thenReturn(Optional.of(view("public-2", "PUBLIC", 1, 2, "공개 작업실 2", null, true)));
        when(venues.recorded(new com.jeeklee.loft.studio.domain.model.studio.StudioId(STUDIO)))
                .thenReturn(Optional.of(view(STUDIO, "ALLOCATED", 2, 1, "방", OWNER, true)));
        when(members.onboarded(new MemberId(OWNER.toString()))).thenReturn(true);
        when(members.isAdmin(new MemberId(ADMIN.toString()))).thenReturn(true);
        when(friends.friendsOf(OWNER)).thenReturn(Set.of(ADMIN));
    }

    static StudioView view(String id, String kind, int floor, int slot, String name, UUID owner, boolean active) {
        return new StudioView(
                new com.jeeklee.loft.studio.domain.model.studio.StudioId(id),
                com.jeeklee.loft.studio.domain.model.studio.StudioKind.valueOf(kind),
                new com.jeeklee.loft.studio.domain.model.studio.FloorSlot(
                        new com.jeeklee.loft.studio.domain.model.studio.FloorNumber(floor),
                        new com.jeeklee.loft.studio.domain.model.studio.SlotNumber(slot)),
                com.jeeklee.loft.studio.domain.model.common.StudioName.of(name),
                com.jeeklee.loft.studio.domain.model.common.StudioIntro.of(""),
                owner == null ? null : new MemberId(owner.toString()),
                false,
                0,
                NOW);
    }

    @Test
    void nonOnboardedOwnerCannotCreateAnEvent() {
        when(members.onboarded(new MemberId(OWNER.toString()))).thenReturn(false);
        error(() -> create("22:00", "23:00"), StudioEventErrorCode.NOT_ALLOWED);
        assertThat(memory.items).isEmpty();
    }

    StudioEventCommand command(String start, String end) {
        return new StudioEventCommand(
                "제목", StudioEventKind.JAM, "내용", LocalDate.of(2026, 11, 19), start, end, true, UUID.randomUUID());
    }

    StudioEvent create(String start, String end) {
        return service.create(OWNER, STUDIO, false, command(start, end));
    }

    void error(Runnable action, StudioEventErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        AbstractException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void invitationCountFinalizationPreservesARacedTakedownAndRedactsLateDeliveries() {
        var created = create("22:00", "23:00");
        var removed = service.takeDown(ADMIN, created.id().value(), created.version());
        clearInvocations(redactor);
        var counts = new StudioEventInvitationCounts(memory, redactor, clock);
        var finished = counts.record(created, 2);
        assertThat(finished.invitedCount()).isEqualTo(2);
        assertThat(finished.cancelReason()).isEqualTo(CancelReason.TAKEDOWN);
        assertThat(finished.version()).isEqualTo(removed.version());
        assertThat(finished.cancelledAt()).isEqualTo(removed.cancelledAt());
        verify(redactor).redact(created.id().value());
    }

    @Test
    void studioListUsesOnlyTheVenueScopedVisibleQuery() {
        var dao = mock(StudioEventDao.class);
        when(dao.visibleForVenue(STUDIO, NOW)).thenReturn(List.of());
        when(dao.visible(NOW)).thenReturn(List.of());
        var queries = new StudioEventQueries(dao, venues, friends, service, clock);
        assertThat(queries.publicList(OWNER, STUDIO).items()).isEmpty();
        verify(dao).visibleForVenue(STUDIO, NOW);
        verify(dao, never()).visible(any());
        queries.publicList(OWNER, null);
        verify(dao).visible(NOW);
    }

    @Test
    void capCountsScheduledOnlyAndExcludesTheEditedOne() {
        var live = create("21:00", "21:30");
        for (int h = 22; h < 27; h++) {
            LocalDate day = h >= 24 ? LocalDate.of(2026, 11, 20) : LocalDate.of(2026, 11, 19);
            service.create(
                    OWNER,
                    STUDIO,
                    false,
                    new StudioEventCommand(
                            "제목",
                            StudioEventKind.JAM,
                            "",
                            day,
                            String.format("%02d:00", h % 24),
                            String.format("%02d:30", h % 24),
                            false,
                            UUID.randomUUID()));
        }
        assertThat(memory.items).hasSize(6);
        error(() -> create("23:30", "00:00"), StudioEventErrorCode.CAP);
        assertThat(live.state(clock.instant())).isEqualTo(StudioEventState.LIVE);
    }

    @Test
    void overlapAdjacentAndEarlyEnd() {
        var g = create("21:00", "22:00");
        error(() -> create("21:59", "22:59"), StudioEventErrorCode.OVERLAP);
        create("22:00", "23:00");
        clock.now = NOW.plusSeconds(103);
        service.end(OWNER, g.id().value(), false, 0);
        assertThat(create("21:01", "21:31").state(clock.instant())).isEqualTo(StudioEventState.LIVE);
        verify(changes, times(4)).changed();
    }

    @Test
    void endingInTheStartMinuteAllowsTheSameMinuteAgain() {
        var g = create("21:00", "22:00");
        clock.now = NOW.plusSeconds(43);
        service.end(OWNER, g.id().value(), false, 0);
        assertThat(create("21:00", "21:30").state(clock.instant())).isEqualTo(StudioEventState.LIVE);
    }

    @Test
    void messagesFlagOffIgnoresNotifyFriends() {
        service = new StudioEventService(
                memory, venues, members, changes, redactor, new StudioEventIds(clock), clock, false);
        assertThat(create("22:00", "23:00").notifyFriends()).isFalse();
    }

    @Test
    void clientIdRetryDoesNotPushTwice() {
        var cmd = command("22:00", "23:00");
        var first = service.create(OWNER, STUDIO, false, cmd);
        assertThat(service.create(OWNER, STUDIO, false, cmd)).isEqualTo(first);
        assertThat(first.invitedCount()).isZero();
        assertThat(first.notifyFriends()).isTrue();
        verify(changes).changed();
    }

    @Test
    void editsRejectStaleAndLiveStartChange() {
        var g = create("22:00", "23:00");
        var edited = service.edit(OWNER, g.id().value(), false, command("22:00", "23:30"), 0);
        assertThat(edited.version()).isEqualTo(1);
        error(() -> service.cancel(OWNER, g.id().value(), false, 0), StudioEventErrorCode.STALE_VERSION);
        clock.now = NOW.plusSeconds(3600);
        error(
                () -> service.edit(OWNER, g.id().value(), false, command("22:01", "23:30"), 1),
                StudioEventErrorCode.START_FIXED);
    }

    @Test
    void ownerCannotMutateAnothersVenueAndAdminOnlyManagesFixedVenues() {
        error(
                () -> service.create(ADMIN, "hall", true, command("22:00", "23:00")),
                StudioEventErrorCode.VENUE_NOT_MANAGEABLE);
        error(() -> service.create(OWNER, "other", false, command("22:00", "23:00")), StudioEventErrorCode.NOT_ALLOWED);
        error(
                () -> service.create(ADMIN, STUDIO, true, command("22:00", "23:00")),
                StudioEventErrorCode.VENUE_NOT_MANAGEABLE);
        var publicEvent = service.create(ADMIN, "public-2", true, command("22:00", "23:00"));
        assertThat(publicEvent.ownerId()).isNull();
        assertThat(publicEvent.notifyFriends()).isFalse();
    }

    @Test
    void moderationRechecksRoleAfterWaitingForTheVenueLock() {
        var g = create("22:00", "23:00");
        memory.onLock =
                key -> when(members.isAdmin(new MemberId(ADMIN.toString()))).thenReturn(false);
        assertThatThrownBy(() -> service.takeDown(ADMIN, g.id().value(), 0))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode())
                                .isEqualTo(com.jeeklee.loft.shared.exception.CommonErrorCode.FORBIDDEN));
        assertThat(memory.find(g.id().value()).orElseThrow().cancelReason()).isNull();
        verifyNoInteractions(redactor);
    }

    @Test
    void takedownRedactsAndSystemCancellationTargetsOnlyActive() {
        var live = create("21:00", "21:30");
        var future = create("22:00", "23:00");
        service.takeDown(ADMIN, future.id().value(), 0);
        verify(redactor).redact(future.id().value());
        service.closeStudio(STUDIO);
        assertThat(memory.find(live.id().value()).orElseThrow().cancelReason()).isEqualTo(CancelReason.STUDIO_CLOSED);
        assertThat(memory.find(future.id().value()).orElseThrow().cancelReason())
                .isEqualTo(CancelReason.TAKEDOWN);
    }

    @Test
    void ownerDeletionLeavesAdminGatheringsAndFinishedHistory() {
        var live = create("21:00", "21:30");
        var publicEvent = service.create(ADMIN, "public-2", true, command("22:00", "23:00"));
        service.deleteOwner(OWNER);
        assertThat(memory.find(live.id().value()).orElseThrow().cancelReason()).isEqualTo(CancelReason.OWNER_DELETED);
        assertThat(memory.find(publicEvent.id().value()).orElseThrow().cancelReason())
                .isNull();
    }

    @Test
    void visitResolvesOnlyLiveStudio() {
        var g = create("22:00", "23:00");
        assertThat(service.studioToVisit(g.id().value())).isEmpty();
        clock.now = NOW.plusSeconds(3600);
        assertThat(service.studioToVisit(g.id().value())).contains(STUDIO);
        service.end(OWNER, g.id().value(), false, 0);
        assertThat(service.studioToVisit(g.id().value())).isEmpty();
        assertThat(service.studioToVisit("missing")).isEmpty();
    }

    @Test
    void listsOrderLiveThenScheduledAndComputeNextTransition() {
        create("23:00", "23:30");
        var live = create("21:00", "22:00");
        create("22:00", "23:00");
        var queries = new StudioEventQueries(memory, venues, friends, service, clock);
        var page = queries.publicList(OWNER, null);
        assertThat(page.items().getFirst().id()).isEqualTo(live.id().value());
        assertThat(page.nextChangeAt()).isEqualTo(NOW.plusSeconds(3600));
        var owner = queries.owner(OWNER, false);
        assertThat(owner.scheduledCount()).isEqualTo(2);
        assertThat(owner.friendCount()).isEqualTo(1);
        assertThat(owner.items()).allSatisfy(i -> assertThat(i.invitedCount()).isZero());
        assertThat(page.items()).allSatisfy(i -> assertThat(i.invitedCount()).isNull());
    }

    @Test
    void pastListHasNinetyDayWindowAndNewestFirst() {
        var early = create("21:00", "21:30");
        var later = create("22:00", "23:00");
        service.cancel(OWNER, later.id().value(), false, 0);
        clock.now = NOW.plus(Duration.ofDays(89));
        var queries = new StudioEventQueries(memory, venues, friends, service, clock);
        assertThat(queries.owner(OWNER, true).items())
                .extracting(StudioEventItem::id)
                .containsExactly(early.id().value(), later.id().value());
        clock.now = NOW.plus(Duration.ofDays(91));
        assertThat(queries.owner(OWNER, true).items()).isEmpty();
        error(() -> queries.get(early.id().value()), StudioEventErrorCode.NOT_FOUND);
    }

    @Test
    void adminVenueClockSpansBothPublicStudios() {
        when(venues.recorded(new com.jeeklee.loft.studio.domain.model.studio.StudioId("public-1")))
                .thenReturn(Optional.of(view("public-1", "PUBLIC", 1, 1, "공개 작업실 1", null, true)));
        service.create(ADMIN, "public-2", true, command("23:00", "23:30"));
        var first = service.create(ADMIN, "public-1", true, command("22:00", "22:30"));
        var queries = new StudioEventQueries(memory, venues, friends, service, clock);
        var result = queries.venues(ADMIN);
        assertThat(result.items())
                .extracting(StudioEventQueries.VenueCount::venue)
                .containsExactly("public-1", "public-2");
        assertThat(result.serverNow()).isEqualTo(NOW);
        assertThat(result.nextChangeAt()).isEqualTo(first.schedule().startsAt());
        service.cancel(ADMIN, first.id().value(), true, 0);
        assertThat(queries.venues(ADMIN).nextChangeAt()).isEqualTo(NOW.plusSeconds(7200));
    }

    static class TestClock extends Clock {
        Instant now = NOW;

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return now;
        }
    }

    static class Memory implements StudioEventRepository, StudioEventDao {
        final Map<String, StudioEvent> items = new LinkedHashMap<>();

        java.util.function.Consumer<String> onLock = key -> {};

        public void lock(String key) {
            onLock.accept(key);
        }

        public Optional<StudioEvent> find(String id) {
            return Optional.ofNullable(items.get(id));
        }

        public Optional<StudioEvent> byClient(UUID actor, UUID client) {
            return items.values().stream()
                    .filter(g -> g.createdBy().value().equals(actor.toString()) && client.equals(g.clientId()))
                    .findFirst();
        }

        public List<StudioEvent> venue(String key) {
            return items.values().stream()
                    .filter(g -> g.venue().key().equals(key))
                    .toList();
        }

        public List<String> ownerVenues(UUID owner) {
            return items.values().stream()
                    .filter(g -> new MemberId(owner.toString()).equals(g.ownerId()))
                    .map(g -> g.venue().key())
                    .distinct()
                    .toList();
        }

        public StudioEvent save(StudioEvent g) {
            items.put(g.id().value(), g);
            return g;
        }

        public int purge(Instant cutoff, int limit) {
            throw new UnsupportedOperationException();
        }

        public List<StudioEvent> visibleForVenue(String key, Instant now) {
            return visible(now).stream()
                    .filter(g -> g.venue().key().equals(key))
                    .toList();
        }

        public List<StudioEvent> visible(Instant now) {
            return items.values().stream()
                    .filter(g -> g.cancelledAt() == null
                            && g.schedule().effectiveEnd().isAfter(now)
                            && g.schedule().startsAt().isBefore(now.plus(Duration.ofDays(30))))
                    .toList();
        }
    }
}
