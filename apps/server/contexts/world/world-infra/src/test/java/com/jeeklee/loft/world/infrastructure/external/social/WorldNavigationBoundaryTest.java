package com.jeeklee.loft.world.infrastructure.external.social;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.social.api.internal.WorldSocialAdapter;
import com.jeeklee.loft.social.application.port.FriendVisits;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.studio.api.internal.StudioGatheringsAdapter;
import com.jeeklee.loft.studio.application.service.StudioEventService;
import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.application.service.WorldNavigationService;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldNavigationBoundaryTest {
    static final String USER = "0190f0f0-0000-7000-8000-000000000001";
    static final String FRIEND = "0190f0f0-0000-7000-8000-000000000002";
    private final SocialService socialService = mock(SocialService.class);
    private final StudioEventService studioEventService = mock(StudioEventService.class);
    private final StudioPasswords studioPasswords = mock(StudioPasswords.class);
    private final WorldExecution worldExecution = mock(WorldExecution.class);
    private final WorldClientDelivery worldClientDelivery = mock(WorldClientDelivery.class);
    private final WorldNavigationService navigation = new WorldNavigationService(
            studioPasswords,
            Runnable::run,
            new WorldVisitTargets(
                    new WorldSocialAdapter(mock(BlockService.class), socialService),
                    new StudioGatheringsAdapter(studioEventService)),
            user -> Optional.empty(),
            worldExecution,
            worldClientDelivery);

    @Test
    void socialRefusalPreventsAdmissionAndMovementAndKeepsTheOwnedError() {
        when(socialService.studioToVisitForWorld(USER, FRIEND))
                .thenReturn(new FriendVisits.Refused(FriendVisits.Refusal.NOT_FRIEND));
        navigation.visitFromSocket(USER, "socket", FRIEND, "secret");
        var error = ArgumentCaptor.forClass(ErrorCode.class);
        verify(worldClientDelivery).error(eq("socket"), error.capture());
        assertThat(error.getValue().getCode()).isEqualTo(FriendVisits.Refusal.NOT_FRIEND.code());
        assertThat(error.getValue().getMessage()).isEqualTo(FriendVisits.Refusal.NOT_FRIEND.message());
        assertThat(error.getValue().getType().name()).isEqualTo(FriendVisits.Refusal.NOT_FRIEND.type());
        verifyNoInteractions(studioPasswords, worldExecution);
    }

    @Test
    void gatheringRefusalPreventsAdmissionAndMovementAndKeepsTheOwnedError() {
        when(studioEventService.studioToVisit("gathering")).thenReturn(Optional.empty());
        navigation.visitGatheringFromSocket(USER, "socket", "gathering");
        var error = ArgumentCaptor.forClass(ErrorCode.class);
        verify(worldClientDelivery).error(eq("socket"), error.capture());
        var owned = StudioEventService.unavailableVisit();
        assertThat(error.getValue().getCode()).isEqualTo(owned.code());
        assertThat(error.getValue().getMessage()).isEqualTo(owned.message());
        assertThat(error.getValue().getType().name()).isEqualTo(owned.type());
        verifyNoInteractions(studioPasswords, worldExecution);
    }

    @Test
    void anAuthorizedVisitCarriesTheUnchangedPasswordGrantAndDestination() {
        when(socialService.studioToVisitForWorld(USER, FRIEND)).thenReturn(new FriendVisits.Studio("studio"));
        when(studioPasswords.check("studio", new ParticipantId(USER), "password"))
                .thenReturn(new EntryGrant.PasswordOk(7));
        when(worldExecution.offer(any())).thenReturn(true);
        navigation.visitFromSocket(USER, "socket", FRIEND, "password");
        verify(worldExecution)
                .offer(new WorldCommand.VisitStudio(
                        new ParticipantId(USER), new ConnectionId("socket"), "studio", new EntryGrant.PasswordOk(7)));
        verifyNoInteractions(worldClientDelivery);
    }
}
