package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.stage.Stage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class StageHearingTest {
    static final ParticipantId A = new ParticipantId("00000000-0000-7000-8000-000000000001"),
            B = new ParticipantId("00000000-0000-7000-8000-000000000002");

    record Case(boolean stage, boolean performer, boolean holder, boolean enabled, boolean blocked) {}

    static Stream<Case> table() {
        Stream.Builder<Case> rows = Stream.builder();
        for (boolean stage : new boolean[] {false, true})
            for (boolean performer : new boolean[] {false, true})
                for (boolean holder : new boolean[] {false, true})
                    for (boolean enabled : new boolean[] {false, true})
                        for (boolean blocked : new boolean[] {false, true})
                            rows.add(new Case(stage, performer, holder, enabled, blocked));
        return rows.build();
    }

    @ParameterizedTest
    @MethodSource("table")
    void complete_table_and_transpose(Case c) {
        Stage stage = c.stage()
                ? new Stage(
                        "item",
                        A,
                        new WorldPoint(0, 0),
                        Facing.DOWN,
                        c.enabled(),
                        c.holder() ? Map.of(B, Instant.EPOCH) : Map.of())
                : null;
        ParticipantId me = c.performer() ? A : B, other = c.performer() ? B : A;
        Set<ParticipantId> peers = c.blocked() ? Set.of() : Set.of(other);
        boolean hears = !c.blocked() && (!c.stage() || !c.performer() || (c.enabled() && c.holder()));
        boolean allowed = !c.blocked() && (!c.stage() || c.performer() || (c.enabled() && c.holder()));
        assertThat(StageHearing.audible(me, peers, stage)).isEqualTo(hears ? Set.of(other) : Set.of());
        assertThat(StageHearing.allowed(me, peers, stage)).isEqualTo(allowed ? Set.of(other) : Set.of());
        Set<ParticipantId> reverse = c.blocked() ? Set.of() : Set.of(me);
        assertThat(StageHearing.allowed(other, reverse, stage).contains(me)).isEqualTo(hears);
    }
}
