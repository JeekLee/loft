package com.jeeklee.loft.world.application.port;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.world.application.dto.FloorBroadcast;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Ruling R3 (review-v2 Minor 3): a bubble or emote never carries a floor seq; a state event always does. */
class FloorBroadcastTest {

    private static final FloorEvent EMOTE = new FloorEvent.EmoteShown(user(1), EmoteKind.CLAP);
    private static final FloorEvent SIT = new FloorEvent.SitState(user(1), null);

    @Test
    void aBubbleOrEmoteHasSeqZero() {
        assertThat(new FloorBroadcast(FLOOR_1, 0, EMOTE, List.of(), Set.of(user(2))).seq())
                .isZero();
        assertThatThrownBy(() -> new FloorBroadcast(FLOOR_1, 1, EMOTE, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FloorBroadcast(FLOOR_1, -1, EMOTE, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aStateEventHasAFloorSeqAndReachesTheWholeFloor() {
        assertThat(new FloorBroadcast(FLOOR_1, 1, SIT, List.of()).seq()).isEqualTo(1);
        assertThatThrownBy(() -> new FloorBroadcast(FLOOR_1, 0, SIT, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FloorBroadcast(FLOOR_1, 2, SIT, List.of(), Set.of(user(2))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
