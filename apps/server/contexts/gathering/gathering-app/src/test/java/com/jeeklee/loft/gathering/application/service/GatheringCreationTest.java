package com.jeeklee.loft.gathering.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.gathering.domain.model.gathering.GatheringId;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringSchedule;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioVenue;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GatheringCreationTest {
    final GatheringService service = mock(GatheringService.class);
    final GatheringFanout fanout = mock(GatheringFanout.class);
    final GatheringCreation creation = new GatheringCreation(service, fanout);
    final UUID actor = UUID.randomUUID();
    final GatheringCommand command = mock(GatheringCommand.class);
    final StudioGathering gathering = StudioGathering.create(
            new GatheringId("019a9c8a-0000-7000-8000-000000000001"),
            new StudioVenue("studio"),
            actor,
            actor,
            GatheringKind.PERFORMANCE,
            "공연",
            "",
            new GatheringSchedule(Instant.parse("2026-11-20T03:00:00Z"), Instant.parse("2026-11-20T04:00:00Z"), null),
            true,
            UUID.randomUUID(),
            Instant.parse("2026-11-19T03:00:00Z"));

    @Test
    void freshOwnerCreateFansOutAfterTheCreateBoundaryAndReturnsStoredCount() {
        when(service.createResult(actor, "studio", false, command))
                .thenReturn(new GatheringService.Created(gathering, true));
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
                .thenReturn(new GatheringService.Created(gathering, false));
        creation.create(actor, "studio", false, command);
        when(service.createResult(actor, "public-2", true, command))
                .thenReturn(new GatheringService.Created(gathering, true));
        creation.create(actor, "public-2", true, command);
        verifyNoInteractions(fanout);
    }

    @Test
    void fanoutFailureKeepsTheCommittedGatheringWithZeroCount() {
        when(service.createResult(actor, "studio", false, command))
                .thenReturn(new GatheringService.Created(gathering, true));
        when(fanout.deliver(gathering)).thenThrow(new IllegalStateException("delivery unavailable"));
        assertThat(creation.create(actor, "studio", false, command)).isEqualTo(gathering);
    }
}
