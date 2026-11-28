package com.jeeklee.loft.social.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.application.port.FriendPresence;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class WorldFriendPresenceTest {
    private static final UserId A = UserId.of("0190f0f0-0000-7000-8000-000000000001");
    private static final UserId B = UserId.of("0190f0f0-0000-7000-8000-000000000002");
    private final WorldAccess world = mock(WorldAccess.class);

    @Test
    void oneLocateForTheWholeSetMapsOnlineAwayGraceAndRoom() {
        doAnswer(call -> {
                    Set<String> users = call.getArgument(0);
                    assertThat(users).containsExactlyInAnyOrder(A.toString(), B.toString());
                    return CompletableFuture.completedFuture(
                            Map.of(A.toString(), at(true, false), B.toString(), at(true, true)));
                })
                .when(world)
                .locate(any());
        var result = new WorldFriendPresence(world, java.time.Duration.ofMillis(500)).locate(Set.of(A, B));
        assertThat(result.get(A))
                .isEqualTo(new FriendPresence.Presence(
                        FriendPresence.Status.ONLINE, new FriendPresence.Floor("3", 3), "room"));
        assertThat(result.get(B).status()).isEqualTo(FriendPresence.Status.AWAY);
        verify(world, times(1)).locate(any());
    }

    @Test
    void disconnectGraceIsOfflineWithoutLocation() {
        when(world.locate(any())).thenReturn(CompletableFuture.completedFuture(Map.of(A.toString(), at(false, true))));
        assertThat(new WorldFriendPresence(world, java.time.Duration.ofMillis(500)).locate(Set.of(A)))
                .containsEntry(A, FriendPresence.Presence.offline());
    }

    @Test
    void timeoutAndFailureHaveNoLocation() {
        when(world.locate(any())).thenReturn(new CompletableFuture<>());
        assertThat(new WorldFriendPresence(world, Duration.ofMillis(5)).locate(Set.of(A)))
                .isEmpty();
        when(world.locate(any())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("failed")));
        assertThat(new WorldFriendPresence(world, java.time.Duration.ofMillis(500)).locate(Set.of(A)))
                .isEmpty();
    }

    private static WorldAccess.Location at(boolean connected, boolean away) {
        return new WorldAccess.Location("3", "room", 48, 48, connected, away, null);
    }

    @Test
    void theLiveStageOfAnAllocatedStudioBecomesPerforming() {
        when(world.locate(any()))
                .thenReturn(CompletableFuture.completedFuture(Map.of(
                        A.toString(),
                        new WorldAccess.Location("3", "room", 48, 48, true, false, new WorldAccess.Performing(3, 2)))));
        assertThat(new WorldFriendPresence(world, java.time.Duration.ofMillis(500))
                        .locate(Set.of(A))
                        .get(A)
                        .performing())
                .isEqualTo(new FriendPresence.Performing(3, 2));
    }
}
