package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_B;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Audible sets (Rulings R1/R2/R4/R8) and bubbles/emotes off the floor seq (R3). Test floor geometry: see
 * {@code WorldFixtures}; spawns (48, 48) and (80, 48), enter 160 px, leave 192 px.
 */
class WorldActorHearingTest extends WorldActorTestBase {

    /** Four ticks always contain exactly one recompute (every fourth tick). */
    private void cycle() {
        advance(settings.tickPeriod().multipliedBy(settings.audibleEveryTicks()));
    }

    private List<AudibleSet> setsOf(int user) {
        return outbox.audibleSetsOf(user(user));
    }

    private Set<ParticipantId> latest(int user) {
        List<AudibleSet> sets = setsOf(user);
        if (sets.isEmpty()) {
            throw new AssertionError("no audible set for user " + user);
        }
        return sets.get(sets.size() - 1).audible();
    }

    private static Set<ParticipantId> users(int... ns) {
        return java.util.Arrays.stream(ns).mapToObj(n -> user(n)).collect(java.util.stream.Collectors.toSet());
    }

    private void block(int blocker, int blocked) {
        actor.tell(new WorldCommand.AddBlock(user(blocker), user(blocked)));
    }

    private void unblock(int blocker, int blocked) {
        actor.tell(new WorldCommand.RemoveBlock(user(blocker), user(blocked)));
    }

    @Test
    void sets_are_recomputed_on_every_fourth_tick_only() {
        join(1, "a");

        tick();
        tick();
        tick();
        assertThat(outbox.audibleSets()).isEmpty();
        tick();

        assertThat(outbox.audibleSets())
                .containsExactly(new AudibleSet(user(1), conn("a"), Set.of(), Set.of(), 1, FLOOR_1, null));
    }

    @Test
    void a_joiner_gets_a_fresh_set_even_if_empty_and_others_add_them() {
        join(1, "a");
        cycle();
        join(2, "b");
        outbox.clear();

        cycle();

        assertThat(latest(1)).isEqualTo(users(2));
        assertThat(latest(2)).isEqualTo(users(1));
        assertThat(setsOf(2).get(0).connection()).isEqualTo(conn("b"));
    }

    @Test
    void nothing_is_sent_when_nothing_changed() {
        join(1, "a");
        join(2, "b");
        cycle();
        outbox.clear();

        cycle();
        cycle();

        assertThat(outbox.audibleSets()).isEmpty();
    }

    @Test
    void a_move_that_changes_no_set_sends_nothing_and_a_move_that_does_sends_only_to_changed_listeners() {
        join(1, "a");
        join(2, "b");
        join(3, "c");
        walk(3, "c", 48, 200); // 152 px from 1, 155 px from 2
        cycle();
        assertThat(latest(3)).isEqualTo(users(1, 2));
        outbox.clear();

        // Known positions from here on: walk() without a snapshot request, which would ask for a fresh set.
        walk(3, "c", new WorldPoint(48, 200), 16, 200); // 155 px from 1, 165 px from 2: within leave, 2 is kept
        cycle();
        assertThat(outbox.audibleSets()).isEmpty();

        walk(2, "b", SPAWN_B, 144, 48); // 2 is now 199 px from 3: dropped both ways; 1 still hears both
        cycle();
        assertThat(outbox.audibleSets()).extracting(AudibleSet::listener).containsExactlyInAnyOrder(user(2), user(3));
        assertThat(latest(2)).isEqualTo(users(1));
        assertThat(latest(3)).isEqualTo(users(1));
    }

    @Test
    void the_elevator_updates_both_floors() {
        join(1, "a");
        join(5, "up");
        walk(5, "up", 32, 224);
        actor.tell(new WorldCommand.UseElevator(user(5), conn("up"), FLOOR_2));
        join(3, "c");
        cycle();
        assertThat(latest(1)).contains(user(3));
        walk(3, "c", 32, 224);
        cycle();
        assertThat(latest(1)).contains(user(3));
        outbox.clear();

        actor.tell(new WorldCommand.UseElevator(user(3), conn("c"), FLOOR_2));
        cycle();

        assertThat(latest(1)).isEmpty();
        assertThat(latest(3)).isEqualTo(users(5));
        assertThat(latest(5)).isEqualTo(users(3));
    }

    @Test
    void someone_who_leaves_drops_out_of_every_set() {
        join(1, "a");
        join(2, "b");
        cycle();

        actor.tell(new WorldCommand.Leave(user(2)));
        cycle();

        assertThat(latest(1)).isEmpty();
    }

    @Test
    void someone_whose_socket_closes_drops_out_of_every_set_at_once_not_at_the_end_of_the_grace() {
        join(1, "a");
        join(2, "b");
        join(3, "c");
        cycle();
        outbox.clear();

        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        cycle();

        // Ruling R19: the allow list never outlives the connection that maintains it.
        assertThat(latest(1)).isEqualTo(users(3));
        assertThat(latest(3)).isEqualTo(users(1));
        assertThat(setsOf(2)).isEmpty(); // nobody to send to during the grace

        outbox.clear();
        advance(settings.grace().plusSeconds(2)); // the grace ends: already out of every set, nothing to send
        assertThat(outbox.audibleSets()).isEmpty();
    }

    @Test
    void a_socket_found_dead_by_the_periodic_check_leaves_the_pairs_too() {
        join(1, "a");
        join(2, "b");
        cycle();

        connections.close(conn("b"));
        advance(settings.checkPeriod().plus(settings.tickPeriod().multipliedBy(settings.audibleEveryTicks())));

        assertThat(latest(1)).isEmpty();
    }

    @Test
    void a_reconnect_starts_with_no_pair_state_and_a_fresh_set() {
        join(1, "a");
        join(2, "b");
        cycle();
        walk(1, "a", 48, 218); // 173 px from 2: connected only through the hysteresis
        cycle();
        assertThat(latest(2)).isEqualTo(users(1));

        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        join(2, "b2"); // back inside one cycle, still at spawn B
        cycle();

        assertThat(latest(1)).isEmpty();
        assertThat(latest(2)).isEmpty();
        assertThat(setsOf(2).get(setsOf(2).size() - 1).connection()).isEqualTo(conn("b2"));
    }

    @Test
    void a_second_tab_replacing_a_live_one_starts_the_pair_fresh() {
        join(1, "a");
        join(2, "b");
        cycle();
        walk(1, "a", 48, 218); // 173 px from 2: connected only through the hysteresis
        cycle();
        assertThat(latest(1)).isEqualTo(users(2));

        join(2, "b2"); // no Disconnect: "b" is still open, the new tab takes the person over (R27)
        cycle();

        // R19: a new voice client starts with no pair state, so at 173 px the pair does not re-enter.
        assertThat(latest(1)).isEmpty();
        assertThat(latest(2)).isEmpty();
        assertThat(setsOf(2).get(setsOf(2).size() - 1).connection()).isEqualTo(conn("b2"));
    }

    @Test
    void a_reconnect_within_the_enter_radius_is_sent_again_to_the_other_side() {
        join(1, "a");
        join(2, "b");
        cycle();
        outbox.clear();

        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        join(2, "b2"); // inside one cycle: 1's set looks unchanged, but 2 is a new voice participant
        cycle();

        assertThat(latest(1)).isEqualTo(users(2));
        assertThat(latest(2)).isEqualTo(users(1));
    }

    @Test
    void a_leave_and_re_join_inside_one_cycle_starts_the_pair_fresh_on_both_sides() {
        join(1, "a");
        join(2, "b");
        cycle();
        walk(1, "a", 48, 218); // 173 px from 2 at spawn B: inside the leave radius, the pair stays connected
        cycle();
        assertThat(latest(1)).isEqualTo(users(2));
        assertThat(latest(2)).isEqualTo(users(1));

        actor.tell(new WorldCommand.Leave(user(2)));
        join(2, "b2"); // spawn A (48, 48) is free now: 170 px from 1, outside the enter radius
        cycle();

        assertThat(latest(1)).isEmpty();
        assertThat(latest(2)).isEmpty();
    }

    @Test
    void a_re_joiner_within_the_enter_radius_is_sent_again_to_those_who_heard_them_before() {
        join(1, "a");
        join(2, "b");
        cycle();
        outbox.clear();

        actor.tell(new WorldCommand.Leave(user(2)));
        join(2, "b2"); // back at a spawn next to 1: a new voice participant for 1, though 1's set looks the same
        cycle();

        assertThat(latest(1)).isEqualTo(users(2));
        assertThat(latest(2)).isEqualTo(users(1));
    }

    @Test
    void a_snapshot_request_or_a_reconnect_gets_a_fresh_copy_of_an_unchanged_set() {
        join(1, "a");
        join(2, "b");
        cycle();
        outbox.clear();

        actor.tell(new WorldCommand.RequestSnapshot(user(1), conn("a")));
        cycle();
        assertThat(outbox.audibleSets()).extracting(AudibleSet::listener).containsExactly(user(1));
        assertThat(latest(1)).isEqualTo(users(2));

        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        join(2, "b2");
        outbox.clear();
        cycle();
        // R19: the reconnect is a new voice client, so the other side is sent its (same) set again too.
        assertThat(outbox.audibleSets()).extracting(AudibleSet::listener).containsExactlyInAnyOrder(user(1), user(2));
        assertThat(setsOf(2).get(0).connection()).isEqualTo(conn("b2"));
    }

    @Test
    void versions_grow_with_every_set_sent() {
        join(1, "a");
        cycle();
        join(2, "b");
        cycle();
        actor.tell(new WorldCommand.Leave(user(2)));
        cycle();
        join(2, "b");
        cycle();

        List<Long> versions =
                outbox.audibleSets().stream().map(AudibleSet::version).toList();
        assertThat(versions).isSorted().doesNotHaveDuplicates();
        assertThat(setsOf(2)).extracting(AudibleSet::version).isSorted().doesNotHaveDuplicates();
    }

    @Test
    void a_block_either_way_silences_the_pair_and_unblocking_restores_it() {
        join(1, "a");
        join(2, "b");
        cycle();

        block(2, 1);
        cycle();
        assertThat(latest(1)).isEmpty();
        assertThat(latest(2)).isEmpty();

        block(1, 2); // both ways
        unblock(2, 1); // one side lifts it: still blocked by the other
        cycle();
        assertThat(latest(1)).isEmpty();

        unblock(1, 2);
        cycle();
        assertThat(latest(1)).isEqualTo(users(2));
        assertThat(latest(2)).isEqualTo(users(1));
    }

    @Test
    void set_blocks_replaces_a_users_blocks_and_the_join_carries_them() {
        join(1, "a");
        actor.tell(new WorldCommand.Join(user(2), profile("u2"), conn("b"), Set.of(user(1))));
        cycle();
        assertThat(latest(1)).isEmpty();
        assertThat(latest(2)).isEmpty();

        actor.tell(new WorldCommand.SetBlocks(user(2), Set.of()));
        cycle();

        assertThat(latest(1)).isEqualTo(users(2));
    }

    @Test
    void a_users_blocks_are_dropped_when_they_leave_the_world() {
        join(1, "a");
        actor.tell(new WorldCommand.Join(user(2), profile("u2"), conn("b"), Set.of(user(1))));
        actor.tell(new WorldCommand.Leave(user(2)));

        join(2, "b"); // came back with no blocks read
        cycle();

        assertThat(latest(2)).isEqualTo(users(1));
    }

    @Test
    void bubbles_and_emotes_are_unnumbered_and_skip_people_in_a_blocked_pair_with_the_sender() {
        join(1, "a");
        join(2, "b");
        join(3, "c");
        block(2, 1);
        long seqBefore = lastSeq(FLOOR_1);
        outbox.clear();

        actor.tell(new WorldCommand.SendChat(user(1), conn("a"), "hi"));
        actor.tell(new WorldCommand.SendEmote(user(1), conn("a"), EmoteKind.HEART));
        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "hey"));

        List<FloorBroadcast> sent = outbox.broadcasts();
        assertThat(sent).hasSize(3).allSatisfy(b -> assertThat(b.seq()).isZero());
        assertThat(sent.get(0).excluded()).isEqualTo(users(2));
        assertThat(sent.get(0).recipients()).containsExactly(conn("a"), conn("c"));
        assertThat(sent.get(1).excluded()).isEqualTo(users(2));
        assertThat(sent.get(1).recipients()).containsExactly(conn("a"), conn("c"));
        assertThat(sent.get(2).excluded()).isEqualTo(users(1));
        assertThat(sent.get(2).recipients()).containsExactly(conn("b"), conn("c"));
        assertThat(eventsTo("b", FloorEvent.ChatBubble.class))
                .extracting(FloorEvent.ChatBubble::userId)
                .containsExactly(user(2));

        // The floor seq did not move, so the next state event follows on directly.
        actor.tell(new WorldCommand.UpdateProfile(user(3), profile("renamed")));
        assertThat(lastSeq(FLOOR_1)).isEqualTo(seqBefore + 1);
    }

    @Test
    void with_no_blocks_a_bubble_reaches_the_whole_floor_with_seq_zero() {
        join(1, "a");
        join(2, "b");
        outbox.clear();

        actor.tell(new WorldCommand.SendChat(user(1), conn("a"), "hi"));

        FloorBroadcast bubble = outbox.broadcasts().get(0);
        assertThat(bubble.seq()).isZero();
        assertThat(bubble.excluded()).isEmpty();
        assertThat(bubble.recipients()).containsExactly(conn("a"), conn("b"));
    }

    @Test
    void the_cadence_is_unaffected_by_a_long_idle_world() {
        join(1, "a");
        advance(Duration.ofSeconds(5));
        assertThat(setsOf(1)).hasSize(1);
    }
}
