package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.presence.Presence;

import static com.jeeklee.loft.world.application.support.WorldFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.PerformState;
import com.jeeklee.loft.world.domain.event.WorldReply;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldActorStageTest extends WorldActorTestBase {
    void room(int n, String c) {
        join(n, c);
        walk(n, c, 48, 80);
        actor.tell(new WorldCommand.EnterStudio(user(n), conn(c), "public-2", EntryGrant.NONE));
    }

    void setupStage() {
        actor.stop();
        actor = new WorldActor(
                settings,
                maps(),
                outbox,
                connections,
                scheduler,
                clock,
                Runnable::run,
                com.jeeklee.loft.world.application.port.WorldMetrics.NONE,
                Runnable::run,
                true);
        actor.start();
        actor.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(2)), List.of(FLOOR_2)));
        room(1, "a");
        room(2, "b");
        room(3, "c");
        outbox.clear();
        actor.tell(new WorldCommand.BeginStage("public-2", "item", user(1)));
    }

    PerformState state() {
        return outbox.performStates().getLast();
    }

    AudibleSet hearing(int n) {
        advance(Duration.ofMillis(200));
        return outbox.audibleSetsOf(user(n)).getLast();
    }

    static com.jeeklee.loft.world.application.port.StageChange began(String item, int performer) {
        return new com.jeeklee.loft.world.application.port.StageChange(
                com.jeeklee.loft.world.application.port.StageChange.Kind.BEGAN, "public-2", item, user(performer));
    }

    static com.jeeklee.loft.world.application.port.StageChange ended(String item, int performer) {
        return new com.jeeklee.loft.world.application.port.StageChange(
                com.jeeklee.loft.world.application.port.StageChange.Kind.ENDED, "public-2", item, user(performer));
    }

    /** M22 FWS (serverB I2): the stage the alerts follow is the world's, begun and ended exactly once. */
    @Test
    void an_accepted_begin_and_playbacks_end_report_the_stage_change_once() {
        setupStage();
        actor.tell(new WorldCommand.BeginStage("public-2", "item", user(1)));
        actor.tell(new WorldCommand.EndStage("public-2", "item"));
        actor.tell(new WorldCommand.EndStage("public-2", "item"));
        assertThat(outbox.stageChanges()).containsExactly(began("item", 1), ended("item", 1));
    }

    @Test
    void the_performer_leaving_the_room_ends_the_stage() {
        setupStage();
        actor.tell(new WorldCommand.StudioChanged(studio("target", 2, 1, user(9))));
        outbox.clear();
        actor.tell(new WorldCommand.VisitStudio(user(1), conn("a"), "target", EntryGrant.NONE));
        assertThat(outbox.stageChanges()).containsExactly(ended("item", 1));
        // Playback's own end later finds no stage and reports nothing again.
        actor.tell(new WorldCommand.EndStage("public-2", "item"));
        assertThat(outbox.stageChanges()).containsExactly(ended("item", 1));
    }

    @Test
    void the_performer_removed_from_the_world_ends_the_stage() {
        setupStage();
        outbox.clear();
        actor.tell(new WorldCommand.Leave(user(1)));
        assertThat(outbox.stageChanges()).containsExactly(ended("item", 1));
    }

    @Test
    void a_listener_leaving_keeps_the_stage() {
        setupStage();
        actor.tell(new WorldCommand.StudioChanged(studio("target", 2, 1, user(9))));
        outbox.clear();
        actor.tell(new WorldCommand.VisitStudio(user(2), conn("b"), "target", EntryGrant.NONE));
        actor.tell(new WorldCommand.Leave(user(3)));
        assertThat(outbox.stageChanges()).isEmpty();
    }

    @Test
    void a_begin_the_world_ignores_reports_nothing() {
        setupStage();
        actor.tell(new WorldCommand.EndStage("public-2", "item"));
        join(4, "d");
        outbox.clear();
        actor.tell(new WorldCommand.BeginStage("public-2", "other", user(4)));
        assertThat(outbox.stageChanges()).isEmpty();
    }

    @Test
    void a_new_item_ends_the_previous_stage_before_it_begins() {
        setupStage();
        outbox.clear();
        actor.tell(new WorldCommand.BeginStage("public-2", "next", user(2)));
        assertThat(outbox.stageChanges()).containsExactly(ended("item", 1), began("next", 2));
    }

    @Test
    void visiting_another_room_ends_the_performers_stage_and_clears_old_hearing() {
        setupStage();
        actor.tell(new WorldCommand.StudioChanged(studio("target", 2, 1, user(9))));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        hearing(1);
        outbox.clear();
        actor.tell(new WorldCommand.VisitStudio(user(1), conn("a"), "target", EntryGrant.NONE));
        assertThat(outbox.performStates()).anySatisfy(s -> {
            assertThat(s.studioId()).isEqualTo("public-2");
            assertThat(s.itemId()).isEmpty();
            assertThat(s.talkbackUserIds()).isEmpty();
        });
        assertThat(hearing(2).audible()).containsExactly(user(3));
        assertThat(hearing(1).audible()).isEmpty();
        assertThat(repliesTo("a")).noneMatch(WorldReply.StudioExited.class::isInstance);
        assertThat(actor.roomMembership().roomOf(user(1)))
                .contains(new com.jeeklee.loft.world.application.port.RoomId("target"));
    }

    @Test
    void visiting_as_a_listener_releases_talkback_without_ending_the_stage() {
        setupStage();
        actor.tell(new WorldCommand.StudioChanged(studio("target", 2, 1, user(9))));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.VisitStudio(user(2), conn("b"), "target", EntryGrant.NONE));
        var oldStage = outbox.performStates().stream()
                .filter(s -> s.studioId().equals("public-2"))
                .toList()
                .getLast();
        assertThat(oldStage.itemId()).isEqualTo("item");
        assertThat(oldStage.talkbackUserIds()).doesNotContain(user(2));
        assertThat(hearing(1).audible()).doesNotContain(user(2));
    }

    @Test
    void begin_teleports_once_and_end_restores_position_and_facing() {
        setupStage();
        assertThat(state().itemId()).isEqualTo("item");
        assertThat(state().recipients()).containsExactly(conn("a"), conn("b"), conn("c"));
        Presence at = presenceOf(freshSnapshot(1, "a"), 1);
        assertThat(BOOTH.contains(at.position())).isTrue();
        assertThat(repliesTo("a")).anyMatch(WorldReply.StageMove.class::isInstance);
        assertThat(repliesTo("b")).noneMatch(WorldReply.StageMove.class::isInstance);
        assertThat(repliesTo("c")).noneMatch(WorldReply.StageMove.class::isInstance);
        tick();
        assertThat(eventsTo("b"))
                .anyMatch(e -> e instanceof com.jeeklee.loft.world.domain.event.FloorEvent.PositionsBatch);
        int count = outbox.performStates().size();
        actor.tell(new WorldCommand.BeginStage("public-2", "item", user(1)));
        actor.tell(new WorldCommand.EndStage("public-2", "wrong"));
        assertThat(outbox.performStates()).hasSize(count);
        actor.tell(new WorldCommand.EndStage("public-2", "item"));
        assertThat(state().itemId()).isEmpty();
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position()).isEqualTo(SPAWN_A);
    }

    @Test
    void hearing_is_asymmetric_and_blocks_win() {
        setupStage();
        assertThat(hearing(1).audible()).isEmpty();
        assertThat(hearing(1).allowed()).containsExactlyInAnyOrder(user(2), user(3));
        assertThat(hearing(2).audible()).containsExactlyInAnyOrder(user(1), user(3));
        assertThat(hearing(2).allowed()).containsExactly(user(3));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        assertThat(hearing(1).audible()).containsExactly(user(2));
        assertThat(hearing(2).allowed()).containsExactlyInAnyOrder(user(1), user(3));
        actor.tell(new WorldCommand.AddBlock(user(1), user(2)));
        assertThat(hearing(1).audible()).isEmpty();
        assertThat(hearing(2).audible()).containsExactly(user(3));
        assertThat(hearing(2).allowed()).containsExactly(user(3));
    }

    @Test
    void holds_expire_and_only_the_performer_controls_talkback() {
        setupStage();
        actor.tell(new WorldCommand.TalkbackHold(user(1), conn("a"), true));
        join(4, "d");
        actor.tell(new WorldCommand.TalkbackHold(user(4), conn("d"), true));
        assertThat(state().talkbackUserIds()).isEmpty();
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.SetTalkbackEnabled(user(2), conn("b"), false));
        assertThat(state().talkbackEnabled()).isTrue();
        advance(Duration.ofSeconds(59));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true)); // duplicate cannot extend hold
        advance(Duration.ofMillis(1200)); // next 5 Hz hearing tick after the 60 s deadline
        assertThat(state().talkbackUserIds()).isEmpty();
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.SetTalkbackEnabled(user(1), conn("a"), false));
        assertThat(state().talkbackUserIds()).isEmpty();
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        assertThat(hearing(1).audible()).isEmpty();
    }

    @Test
    void grace_keeps_booth_and_reconnect_publishes_connected_after_baseline() {
        setupStage();
        WorldPoint booth = presenceOf(freshSnapshot(1, "a"), 1).position();
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        assertThat(state().talkbackUserIds()).isEmpty();
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        assertThat(state().performerConnected()).isFalse();
        join(1, "a2");
        assertThat(state().performerConnected()).isTrue();
        assertThat(presenceOf(snapshotOf("a2"), 1).position()).isEqualTo(booth);
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a2")));
        advance(settings.grace().plusSeconds(1));
        assertThat(state().itemId()).isEmpty();
    }

    @Test
    void performer_cannot_leave_booth_and_other_people_cannot_enter_it() {
        setupStage();
        WorldPoint booth = presenceOf(freshSnapshot(1, "a"), 1).position();
        advance(Duration.ofSeconds(1));
        move(1, "a", 144, 112);
        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.PositionCorrection.class);
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position()).isEqualTo(booth);
        walk(2, "b", 144, 112);
        advance(Duration.ofSeconds(1)); // enough speed budget: rejection must come from the closed booth
        move(2, "b", 176, 112);
        assertThat(lastReplyTo("b")).isInstanceOf(WorldReply.PositionCorrection.class);
    }

    @Test
    void flags_absence_and_departure() {
        actor.tell(new WorldCommand.BeginStage("missing", "item", user(1)));
        assertThat(outbox.performStates()).isEmpty();
        setupStage();
        actor.tell(new WorldCommand.Leave(user(1)));
        assertThat(state().itemId()).isEmpty();
        long version = state().version();
        actor.tell(new WorldCommand.BeginStage("public-2", "absent", user(1)));
        assertThat(state().version()).isEqualTo(version);
    }

    @Test
    void seated_performer_stands_and_returns_to_saved_seat_point_standing() {
        setupStage();
        actor.tell(new WorldCommand.EndStage("public-2", "item"));
        walk(1, "a", 48, 208);
        actor.tell(new WorldCommand.Sit(user(1), conn("a"), "sofa-1"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seated()).isTrue();
        outbox.clear();
        actor.tell(new WorldCommand.BeginStage("public-2", "item2", user(1)));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seated()).isFalse();
        assertThat(eventsTo("b")).contains(new com.jeeklee.loft.world.domain.event.FloorEvent.SitState(user(1), null));
        actor.tell(new WorldCommand.EndStage("public-2", "item2"));
        Presence back = presenceOf(freshSnapshot(1, "a"), 1);
        assertThat(back.position()).isEqualTo(new WorldPoint(48, 208));
        assertThat(back.facing()).isEqualTo(Facing.DOWN);
        assertThat(back.seated()).isFalse();
    }

    @Test
    void release_and_leave_clear_holders_and_room_versions_survive_emptying() {
        setupStage();
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), false));
        assertThat(state().talkbackUserIds()).isEmpty();
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.Leave(user(2)));
        assertThat(state().talkbackUserIds()).isEmpty();
        actor.tell(new WorldCommand.Leave(user(1)));
        long before = state().version();
        actor.tell(new WorldCommand.Leave(user(3)));
        room(4, "d");
        assertThat(state().version()).isGreaterThan(before);
        assertThat(state().itemId()).isEmpty();
    }

    @Test
    void disabled_stage_is_inert_and_room_close_clears_stage() {
        setupStage();
        actor.tell(new WorldCommand.StudioClosed("public-2"));
        assertThat(state().itemId()).isEmpty();
        actor.stop();
        actor = new WorldActor(settings, maps(), outbox, connections, scheduler, clock, Runnable::run);
        outbox.clear();
        actor.tell(new WorldCommand.BeginStage("public-2", "item", user(2)));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        actor.tell(new WorldCommand.SetTalkbackEnabled(user(2), conn("b"), false));
        assertThat(outbox.performStates()).isEmpty();
    }

    private com.jeeklee.loft.world.application.port.Whereabouts locate(int n) {
        var answer = new java.util.concurrent.CompletableFuture<
                java.util.Map<ParticipantId, com.jeeklee.loft.world.application.port.Whereabouts>>();
        actor.tell(new WorldCommand.Locate(java.util.Set.of(user(n)), answer));
        return answer.join().get(user(n));
    }

    @Test
    void locate_reports_the_floor_and_slot_of_a_live_stage_only_in_an_allocated_studio() {
        setupStage();
        assertThat(locate(1).performing())
                .as("public studios have no floor/slot to show")
                .isNull();
        actor.tell(new WorldCommand.StudioChanged(studio("own", 2, 3, user(1))));
        actor.tell(new WorldCommand.VisitStudio(user(1), conn("a"), "own", EntryGrant.NONE));
        actor.tell(new WorldCommand.BeginStage("own", "item-own", user(1)));
        assertThat(locate(1).performing())
                .isEqualTo(new com.jeeklee.loft.world.application.port.Whereabouts.Performing(2, 3));
        assertThat(locate(2).performing()).as("a listener is not the performer").isNull();
        actor.tell(new WorldCommand.EndStage("own", "item-own"));
        assertThat(locate(1).performing()).isNull();
    }
}
