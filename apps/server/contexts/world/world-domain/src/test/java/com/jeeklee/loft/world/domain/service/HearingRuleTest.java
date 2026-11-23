package com.jeeklee.loft.world.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.world.domain.model.hearing.BlockedPairs;
import com.jeeklee.loft.world.domain.model.hearing.Hearer;
import com.jeeklee.loft.world.domain.model.hearing.HearingPair;
import com.jeeklee.loft.world.domain.model.hearing.HearingRange;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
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

        Set<HearingPair> before = heardBefore ? Set.of(HearingPair.of(ME, YOU)) : Set.of();
        Set<HearingPair> pairs = rule.pairs(List.of(me, you), blocks, before);

        assertThat(HearingRule.audibleOf(ME, pairs).contains(YOU)).as(name).isEqualTo(expected);
        assertThat(HearingRule.audibleOf(YOU, pairs).contains(ME))
                .as(name + ", both ways")
                .isEqualTo(expected);
        assertThat(rule.hears(you, me, blocks, heardBefore))
                .as(name + ", asked the other way")
                .isEqualTo(expected);
    }

    @Test
    void aBlockInEitherDirectionSilencesBothSides() {
        Hearer me = at(ME, ORIGIN, null);
        Hearer you = at(YOU, right(1), null);
        // Only "you blocked me" is recorded; the rule asks the pairs both ways round.
        BlockedPairs youBlockedMe = (a, b) -> (a.equals(YOU) && b.equals(ME)) || (a.equals(ME) && b.equals(YOU));
        BlockedPairs oneWayOnly = (a, b) -> a.equals(YOU) && b.equals(ME);

        assertThat(rule.pairs(List.of(me, you), youBlockedMe, Set.of())).isEmpty();
        assertThat(rule.pairs(List.of(you, me), youBlockedMe, Set.of())).isEmpty();
        assertThat(rule.pairs(List.of(me, you), oneWayOnly, Set.of())).isEmpty();
        assertThat(rule.pairs(List.of(you, me), oneWayOnly, Set.of())).isEmpty();
    }

    @Test
    void theListenerNeverHearsThemselves() {
        Hearer me = at(ME, ORIGIN, null);

        assertThat(rule.hears(me, me, NONE, true)).isFalse();
        assertThat(rule.pairs(List.of(at(ME, ORIGIN, "studio-1")), NONE, Set.of()))
                .isEmpty();
        assertThatThrownBy(() -> HearingPair.of(ME, ME)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void distanceIsEuclideanBetweenFeet() {
        Hearer me = at(ME, ORIGIN, null);
        // 3-4-5: 96 px across and 128 px down = 160 px = exactly the enter radius.
        Hearer diagonal = at(YOU, new WorldPoint(ORIGIN.x() + 96, ORIGIN.y() + 128), null);
        Hearer justOut = at(YOU, new WorldPoint(ORIGIN.x() + 97, ORIGIN.y() + 128), null);

        assertThat(rule.pairs(List.of(me, diagonal), NONE, Set.of())).containsExactly(HearingPair.of(ME, YOU));
        assertThat(rule.pairs(List.of(me, justOut), NONE, Set.of())).isEmpty();
    }

    @Test
    void manyPeopleAreJudgedEachOnTheirOwn() {
        Hearer me = at(ME, ORIGIN, null);
        Hearer near = at(id(2), right(2), null);
        Hearer keep = at(id(3), right(5.5), null);
        Hearer far = at(id(4), right(8), null);
        Hearer roomed = at(id(5), right(1), "studio-1");

        Set<HearingPair> before =
                Set.of(HearingPair.of(ME, id(3)), HearingPair.of(ME, id(4)), HearingPair.of(ME, id(5)));
        Set<HearingPair> pairs = rule.pairs(List.of(me, near, keep, far, roomed), NONE, before);

        assertThat(HearingRule.audibleOf(ME, pairs)).containsExactlyInAnyOrder(id(2), id(3));
        // 2 and 3 are 3.5 tiles apart, 3 and 4 are 2.5: both enter. 2 and 4 are 6 apart and were not connected.
        assertThat(HearingRule.audibleOf(id(3), pairs)).containsExactlyInAnyOrder(ME, id(2), id(4));
    }

    @Test
    void aPairIsTheSameWhicheverWayRoundItIsNamed() {
        assertThat(HearingPair.of(ME, YOU)).isEqualTo(HearingPair.of(YOU, ME));
        assertThat(HearingPair.of(YOU, ME).contains(ME)).isTrue();
        assertThat(HearingPair.of(YOU, ME).other(ME)).isEqualTo(YOU);
        assertThat(HearingPair.of(YOU, ME).contains(id(3))).isFalse();
    }

    /**
     * Ruling R18: for random people, rooms, one-way blocks and previous pair states, the pair set gives every
     * listener a set that the other side mirrors, and each pair is decided by {@link HearingRule#hears} once.
     */
    @Test
    void randomFloorsGiveSymmetricSets() {
        Random random = new Random(18);
        for (int trial = 0; trial < 500; trial++) {
            int n = 2 + random.nextInt(8);
            List<Hearer> floor = new ArrayList<>();
            for (int i = 1; i <= n; i++) {
                String room = random.nextInt(4) == 0 ? "studio-" + random.nextInt(2) : null;
                floor.add(at(id(i), new WorldPoint(random.nextInt(320), random.nextInt(256)), room));
            }
            Set<List<ParticipantId>> oneWay = new HashSet<>();
            Set<HearingPair> before = new HashSet<>();
            for (Hearer a : floor) {
                for (Hearer b : floor) {
                    if (!a.id().equals(b.id()) && random.nextInt(10) == 0) {
                        oneWay.add(List.of(a.id(), b.id()));
                    }
                    if (!a.id().equals(b.id()) && random.nextBoolean()) {
                        before.add(HearingPair.of(a.id(), b.id()));
                    }
                }
            }
            BlockedPairs blocks = (a, b) -> oneWay.contains(List.of(a, b));

            Set<HearingPair> pairs = rule.pairs(floor, blocks, before);

            for (Hearer a : floor) {
                assertThat(HearingRule.audibleOf(a.id(), pairs)).doesNotContain(a.id());
                for (Hearer b : floor) {
                    boolean aHearsB = HearingRule.audibleOf(a.id(), pairs).contains(b.id());
                    assertThat(HearingRule.audibleOf(b.id(), pairs).contains(a.id()))
                            .as("trial %d: %s and %s", trial, a.id(), b.id())
                            .isEqualTo(aHearsB);
                    if (!a.id().equals(b.id())) {
                        boolean connected = before.contains(HearingPair.of(a.id(), b.id()));
                        assertThat(aHearsB).isEqualTo(rule.hears(a, b, blocks, connected));
                    }
                }
            }
        }
    }

    @Test
    void rangeDefaultsAreTwoTilesFullGainFiveToEnterAndSixToLeave() {
        assertThat(HearingRange.defaults()).isEqualTo(new HearingRange(2.0 * TILE, 5.0 * TILE, 6.0 * TILE));
    }
}
