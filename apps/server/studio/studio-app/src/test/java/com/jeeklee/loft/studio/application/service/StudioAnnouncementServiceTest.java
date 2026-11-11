package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.application.repository.*;
import com.jeeklee.loft.studio.domain.model.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class StudioAnnouncementServiceTest {
    private final StudioRepository studios = mock(StudioRepository.class);
    private final StudioAnnouncementRepository announcements = mock(StudioAnnouncementRepository.class);
    private final StudioMembers members = mock(StudioMembers.class);
    private final StudioAnnouncementAudience audience = mock(StudioAnnouncementAudience.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final Instant now = Instant.parse("2026-11-10T15:00:00Z");
    private final MemberId owner = new MemberId("00000000-0000-0000-0000-000000000001");
    private final MemberId other = new MemberId("00000000-0000-0000-0000-000000000002");
    private final MemberId admin = new MemberId("00000000-0000-0000-0000-000000000003");
    private final StudioId id = new StudioId("00000000-0000-0000-0000-000000000004");
    private final StudioAnnouncementService service = new StudioAnnouncementService(
            studios,
            announcements,
            members,
            audience,
            events,
            Clock.fixed(now, ZoneOffset.UTC),
            new StudioAnnouncements(true));
    private final StudioAnnouncementService.Input input = new StudioAnnouncementService.Input(
            "공지", "내용", LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 12), false);

    private Studio allocated() {
        return Studio.allocate(id, FloorSlot.of(2, 1), StudioName.of("작업실"), StudioIntro.of(""), owner, now);
    }

    private void seed(Studio studio) {
        when(studios.findById(id)).thenReturn(Optional.of(studio));
        when(studios.lockById(id)).thenReturn(Optional.of(studio));
        when(studios.findActiveByOwner(owner)).thenReturn(Optional.of(studio));
        when(announcements.findByStudio(id)).thenReturn(List.of());
        when(announcements.save(any())).thenAnswer(i -> i.getArgument(0));
        when(members.isAdmin(admin)).thenReturn(true);
    }

    @Test
    void ownerWritesLockAndBumpRevisionAndPublish() {
        seed(allocated());
        var created = service.create(owner, input);
        assertThat(created.version()).isZero();
        verify(studios).lockById(id);
        verify(studios).bumpAnnouncementsRevision(id);
        verify(events).publishEvent(new StudioAnnouncementsChanged(id));
        assertThatThrownBy(() -> service.create(other, input)).hasMessageContaining("own");
    }

    @Test
    void adminAllocatedWriteRefusedButTakeDownAllowedAndVersionChecked() {
        seed(allocated());
        assertThatThrownBy(() -> service.createAsAdmin(admin, id, input)).hasMessageContaining("public");
        var item = StudioAnnouncement.create(
                UUID.randomUUID(), id, "공지", "", input.startDate(), input.endDate(), false, now);
        when(announcements.findByStudio(id)).thenReturn(List.of(item));
        assertThatThrownBy(() -> service.takeDownAsAdmin(admin, id, item.id(), 1))
                .hasMessageContaining("version");
        assertThat(service.takeDownAsAdmin(admin, id, item.id(), 0).state(now))
                .isEqualTo(StudioAnnouncement.State.ENDED);
    }

    @Test
    void visitorAudienceOwnerAnywhereInsideAndPublicAdmin() {
        seed(allocated());
        assertThat(service.visitor(owner, false, id).items()).isEmpty();
        assertThatThrownBy(() -> service.visitor(other, false, id)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> service.visitor(admin, true, id)).isInstanceOf(RuntimeException.class);
        when(audience.isInside(other, id)).thenReturn(true);
        assertThat(service.visitor(other, false, id).items()).isEmpty();
        Studio pub = Studio.restore(
                new StudioId("public-1"),
                StudioKind.PUBLIC,
                FloorSlot.of(1, 1),
                StudioName.of("공개"),
                StudioIntro.of(""),
                null,
                null,
                0,
                StudioStatus.ALLOCATED,
                now,
                null,
                0);
        when(studios.findById(pub.id())).thenReturn(Optional.of(pub));
        when(announcements.findByStudio(pub.id())).thenReturn(List.of());
        assertThat(service.visitor(admin, true, pub.id()).items()).isEmpty();
        assertThatThrownBy(() -> service.visitor(admin, false, pub.id())).isInstanceOf(RuntimeException.class);
    }

    @Test
    void limitsRejectWithoutSavingOrBumpingRevision() {
        seed(allocated());
        var ten = java.util.stream.IntStream.range(0, 10)
                .mapToObj(n -> StudioAnnouncement.create(
                        UUID.randomUUID(), id, "공지", "", input.startDate(), input.endDate(), false, now))
                .toList();
        when(announcements.findByStudio(id)).thenReturn(ten);
        assertThatThrownBy(() -> service.create(owner, input)).hasMessageContaining("10");
        verify(announcements, never()).save(any());
        verify(studios, never()).bumpAnnouncementsRevision(any());
    }

    @Test
    void adminPublicCreateEditAndVersionConflict() {
        var pub = Studio.restore(
                id,
                StudioKind.PUBLIC,
                FloorSlot.of(1, 1),
                StudioName.of("공개"),
                StudioIntro.of(""),
                null,
                null,
                0,
                StudioStatus.ALLOCATED,
                now,
                null,
                0);
        seed(pub);
        var created = service.createAsAdmin(admin, id, input);
        when(announcements.findByStudio(id)).thenReturn(List.of(created));
        assertThatThrownBy(() -> service.editAsAdmin(admin, id, created.id(), input, 1))
                .hasMessageContaining("version");
        var edited = service.editAsAdmin(admin, id, created.id(), input, 0);
        assertThat(edited.version()).isEqualTo(1);
        verify(studios, times(2)).bumpAnnouncementsRevision(id);
    }

    @Test
    void flagOffBlocksServiceCallsBeforeReadingOrLocking() {
        var disabled = new StudioAnnouncementService(
                studios,
                announcements,
                members,
                audience,
                events,
                Clock.fixed(now, ZoneOffset.UTC),
                new StudioAnnouncements(false));
        assertThatThrownBy(() -> disabled.create(owner, input)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> disabled.visitor(owner, false, id)).isInstanceOf(RuntimeException.class);
        verifyNoInteractions(studios, announcements, members, audience, events);
    }

    @Test
    void managementKeepsExactlyThirtyDaysOfEndedItems() {
        seed(allocated());
        Instant cutoff = now.minus(Duration.ofDays(30));
        var retained = new StudioAnnouncement(
                UUID.randomUUID(),
                id,
                AnnouncementTitle.of("과거"),
                AnnouncementBody.of(""),
                cutoff.minusSeconds(86400),
                cutoff,
                false,
                null,
                0,
                cutoff.minusSeconds(86400),
                cutoff);
        var expired = new StudioAnnouncement(
                UUID.randomUUID(),
                id,
                AnnouncementTitle.of("지난"),
                AnnouncementBody.of(""),
                cutoff.minusSeconds(86400),
                cutoff.minusSeconds(1),
                false,
                null,
                0,
                cutoff.minusSeconds(86400),
                cutoff);
        when(announcements.findByStudio(id)).thenReturn(List.of(retained, expired));
        assertThat(service.list(owner).ended()).containsExactly(retained);
        assertThat(service.list(owner).items()).isEmpty();
    }

    @Test
    void nextChangeAndRetentionAndSorting() {
        seed(allocated());
        var scheduled = StudioAnnouncement.create(
                UUID.randomUUID(), id, "예약", "", input.startDate().plusDays(1), input.endDate(), false, now);
        var active = StudioAnnouncement.create(
                UUID.randomUUID(), id, "게시", "", input.startDate(), input.endDate(), false, now);
        when(announcements.findByStudio(id)).thenReturn(List.of(scheduled, active));
        var result = service.visitor(owner, false, id);
        assertThat(result.items()).containsExactly(active);
        assertThat(result.nextChangeAt()).isEqualTo(scheduled.startsAt());
    }
}
