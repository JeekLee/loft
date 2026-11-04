package com.jeeklee.loft.world.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.domain.model.BlockedPairs;
import com.jeeklee.loft.world.domain.model.Hearer;
import com.jeeklee.loft.world.domain.model.HearingRange;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class HearingRuleTest {

    private static final int TILE = MovementRules.TILE_SIZE_PX;
    private static final ParticipantId ME = id(1);
    private static final ParticipantId YOU = id(2);
    private static final WorldPoint ORIGIN = new WorldPoint(100, 100);
    private static final BlockedPairs NONE = (a, b) -> false;

    private final HearingRule rule = new HearingRule(HearingRange.defaults());

    private static ParticipantId id(int n) {
        return new ParticipantId(String.format("00000000-0000-7000-8000-%012d", n));
    }

    /** A point {@code tiles} tiles to the right of {@link #ORIGIN} (rounded to whole pixels). */
    private static WorldPoint right(double tiles) {
        return new WorldPoint(ORIGIN.x() + (int) Math.round(tiles * TILE), ORIGIN.y());
    }

    private static Hearer at(ParticipantId who, WorldPoint where, @Nullable String room) {
        return new Hearer(who, where, room);
    }

    static Stream<Arguments> table() {
        return Stream.of(
                // tiles apart, my room, your room, heard before, blocked, expected
                Arguments.of("4.9 tiles in the open hears", 4.9, null, null, false, false, true),
                Arguments.of("5.5 tiles stays if heard before", 5.5, null, null, true, false, true),
                Arguments.of("5.5 tiles does not start hearing", 5.5, null, null, false, false, false),
                Arguments.of("6.1 tiles drops even if heard before", 6.1, null, null, true, false, false),
                Arguments.of("exactly 5 tiles enters", 5.0, null, null, false, false, true),
                Arguments.of("exactly 6 tiles stays", 6.0, null, null, true, false, true),
                Arguments.of("same room far apart hears", 30.0, "studio-1", "studio-1", false, false, true),
                Arguments.of(
                        "inside vs outside never, even next to each other", 1.0, "studio-1", null, true, false, false),
                Arguments.of("outside vs inside never", 1.0, null, "studio-1", false, false, false),
                Arguments.of("different rooms never", 1.0, "studio-1", "studio-2", true, false, false),
                Arguments.of("blocked pair never, close", 1.0, null, null, true, true, false),
                Arguments.of("blocked pair never, same room", 1.0, "studio-1", "studio-1", true, true, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    void table(
            String name,
            double tiles,
            @Nullable String myRoom,
            @Nullable String yourRoom,
            boolean heardBefore,
            boolean blocked,
            boolean expected) {
        Hearer me = at(ME, ORIGIN, myRoom);
        Hearer you = at(YOU, right(tiles), yourRoom);
        BlockedPairs blocks = blocked ? (a, b) -> true : NONE;

        Set<ParticipantId> heard = rule.audible(me, List.of(me, you), blocks, heardBefore ? Set.of(YOU) : Set.of());

        assertThat(heard.contains(YOU)).as(name).isEqualTo(expected);
    }

    @Test
    void aBlockInEitherDirectionSilencesBothSides() {
        Hearer me = at(ME, ORIGIN, null);
        Hearer you = at(YOU, right(1), null);
        // Only "you blocked me" is recorded; the rule asks the pairs both ways round.
        BlockedPairs youBlockedMe = (a, b) -> (a.equals(YOU) && b.equals(ME)) || (a.equals(ME) && b.equals(YOU));
        BlockedPairs oneWayOnly = (a, b) -> a.equals(YOU) && b.equals(ME);

        assertThat(rule.audible(me, List.of(me, you), youBlockedMe, Set.of())).isEmpty();
        assertThat(rule.audible(you, List.of(me, you), youBlockedMe, Set.of())).isEmpty();
        assertThat(rule.audible(me, List.of(me, you), oneWayOnly, Set.of())).isEmpty();
        assertThat(rule.audible(you, List.of(me, you), oneWayOnly, Set.of())).isEmpty();
    }

    @Test
    void theListenerNeverHearsThemselves() {
        Hearer me = at(ME, ORIGIN, null);

        assertThat(rule.audible(me, List.of(me), NONE, Set.of(ME))).isEmpty();
        assertThat(rule.audible(at(ME, ORIGIN, "studio-1"), List.of(at(ME, ORIGIN, "studio-1")), NONE, Set.of()))
                .isEmpty();
    }

    @Test
    void distanceIsEuclideanBetweenFeet() {
        Hearer me = at(ME, ORIGIN, null);
        // 3-4-5: 96 px across and 128 px down = 160 px = exactly the enter radius.
        Hearer diagonal = at(YOU, new WorldPoint(ORIGIN.x() + 96, ORIGIN.y() + 128), null);
        Hearer justOut = at(YOU, new WorldPoint(ORIGIN.x() + 97, ORIGIN.y() + 128), null);

        assertThat(rule.audible(me, List.of(me, diagonal), NONE, Set.of())).containsExactly(YOU);
        assertThat(rule.audible(me, List.of(me, justOut), NONE, Set.of())).isEmpty();
    }

    @Test
    void manyPeopleAreJudgedEachOnTheirOwn() {
        Hearer me = at(ME, ORIGIN, null);
        Hearer near = at(id(2), right(2), null);
        Hearer keep = at(id(3), right(5.5), null);
        Hearer far = at(id(4), right(8), null);
        Hearer roomed = at(id(5), right(1), "studio-1");

        assertThat(rule.audible(me, List.of(me, near, keep, far, roomed), NONE, Set.of(id(3), id(4), id(5))))
                .containsExactlyInAnyOrder(id(2), id(3));
    }

    @Test
    void rangeDefaultsAreFiveTilesToEnterAndSixToLeave() {
        assertThat(HearingRange.defaults()).isEqualTo(new HearingRange(5.0 * TILE, 6.0 * TILE));
    }
}
