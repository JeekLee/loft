package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.application.port.FriendPresence;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.application.dto.RoomId;
import com.jeeklee.loft.world.application.dto.Whereabouts;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldFriendPresenceTest {
    private static final UserId A = UserId.of("0190f0f0-0000-7000-8000-000000000001");
    private static final UserId B = UserId.of("0190f0f0-0000-7000-8000-000000000002");
    private final WorldRealtime world = mock(WorldRealtime.class);

    @Test
    void oneLocateForTheWholeSetMapsOnlineAwayGraceAndRoom() {
        doAnswer(call -> {
                    var c = (WorldCommand.Locate) call.getArgument(0);
                    assertThat(c.participants())
                            .containsExactlyInAnyOrder(
                                    new ParticipantId(A.value().toString()),
                                    new ParticipantId(B.value().toString()));
                    c.answer()
                            .complete(Map.of(
                                    new ParticipantId(A.value().toString()),
                                    at(true, false),
                                    new ParticipantId(B.value().toString()),
                                    at(true, true)));
                    return null;
                })
                .when(world)
                .tell(any());
        var result = new WorldFriendPresence(world, java.time.Duration.ofMillis(500)).locate(Set.of(A, B));
        assertThat(result.get(A))
                .isEqualTo(new FriendPresence.Presence(
                        FriendPresence.Status.ONLINE, new FriendPresence.Floor("3", 3), "room"));
        assertThat(result.get(B).status()).isEqualTo(FriendPresence.Status.AWAY);
        verify(world, times(1)).tell(any(WorldCommand.Locate.class));
    }

    @Test
    void disconnectGraceIsOfflineWithoutLocation() {
        doAnswer(call -> {
                    ((WorldCommand.Locate) call.getArgument(0))
                            .answer()
                            .complete(Map.of(new ParticipantId(A.value().toString()), at(false, true)));
                    return null;
                })
                .when(world)
                .tell(any());
        assertThat(new WorldFriendPresence(world, java.time.Duration.ofMillis(500)).locate(Set.of(A)))
                .containsEntry(A, FriendPresence.Presence.offline());
    }

    @Test
    void timeoutAndFailureHaveNoLocation() {
        assertThat(new WorldFriendPresence(world, Duration.ofMillis(5)).locate(Set.of(A)))
                .isEmpty();
        doAnswer(call -> {
                    ((WorldCommand.Locate) call.getArgument(0))
                            .answer()
                            .completeExceptionally(new IllegalStateException("failed"));
                    return null;
                })
                .when(world)
                .tell(any());
        assertThat(new WorldFriendPresence(world, java.time.Duration.ofMillis(500)).locate(Set.of(A)))
                .isEmpty();
    }

    private static Whereabouts at(boolean connected, boolean away) {
        return new Whereabouts(new FloorId("3"), new RoomId("room"), new WorldPoint(48, 48), connected, away);
    }

    @Test
    void theLiveStageOfAnAllocatedStudioBecomesPerforming() {
        doAnswer(call -> {
                    ((WorldCommand.Locate) call.getArgument(0))
                            .answer()
                            .complete(Map.of(
                                    new ParticipantId(A.value().toString()),
                                    new Whereabouts(
                                            new FloorId("3"),
                                            new RoomId("room"),
                                            new WorldPoint(48, 48),
                                            true,
                                            false,
                                            new Whereabouts.Performing(3, 2))));
                    return null;
                })
                .when(world)
                .tell(any());
        assertThat(new WorldFriendPresence(world, java.time.Duration.ofMillis(500))
                        .locate(Set.of(A))
                        .get(A)
                        .performing())
                .isEqualTo(new FriendPresence.Performing(3, 2));
    }
}
