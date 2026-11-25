package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventId;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventSchedule;
import com.jeeklee.loft.studio.domain.model.event.StudioVenue;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudioEventCreationTest {
    final StudioEventService service = mock(StudioEventService.class);
    final StudioEventFanout fanout = mock(StudioEventFanout.class);
    final StudioEventCreation creation = new StudioEventCreation(service, fanout);
    final UUID actor = UUID.randomUUID();
    final StudioEventCommand command = new StudioEventCommand(
            "공연",
            StudioEventKind.PERFORMANCE,
            "",
            LocalDate.of(2026, 11, 20),
            "12:00",
            "13:00",
            true,
            UUID.randomUUID());
    final StudioEvent gathering = StudioEvent.create(
            new StudioEventId("019a9c8a-0000-7000-8000-000000000001"),
            new StudioVenue("studio"),
            actor,
            actor,
            StudioEventKind.PERFORMANCE,
            "공연",
            "",
            new StudioEventSchedule(Instant.parse("2026-11-20T03:00:00Z"), Instant.parse("2026-11-20T04:00:00Z"), null),
            true,
            UUID.randomUUID(),
            Instant.parse("2026-11-19T03:00:00Z"));

    @Test
    void freshOwnerCreateFansOutAfterTheCreateBoundaryAndReturnsStoredCount() {
        when(service.createResult(actor, "studio", false, command))
                .thenReturn(new StudioEventService.Created(gathering, true));
        var stored = gathering.withInvitedCount(2, gathering.updatedAt());
        when(fanout.deliver(gathering)).thenReturn(stored);
        assertThat(creation.create(actor, "studio", false, command).invitedCount())
                .isEqualTo(2);
        var order = inOrder(service, fanout);
        order.verify(service).createResult(actor, "studio", false, command);
        order.verify(fanout).deliver(gathering);
    }

    @Test
    void replayAndAdminNeverFanOut() {
        when(service.createResult(actor, "studio", false, command))
                .thenReturn(new StudioEventService.Created(gathering, false));
        creation.create(actor, "studio", false, command);
        when(service.createResult(actor, "public-2", true, command))
                .thenReturn(new StudioEventService.Created(gathering, true));
        creation.create(actor, "public-2", true, command);
        verifyNoInteractions(fanout);
    }

    @Test
    void fanoutFailureKeepsTheCommittedGatheringWithZeroCount() {
        when(service.createResult(actor, "studio", false, command))
                .thenReturn(new StudioEventService.Created(gathering, true));
        when(fanout.deliver(gathering)).thenThrow(new IllegalStateException("delivery unavailable"));
        assertThat(creation.create(actor, "studio", false, command)).isEqualTo(gathering);
    }
}
