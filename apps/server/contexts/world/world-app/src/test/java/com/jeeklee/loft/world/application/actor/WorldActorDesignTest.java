package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;

import static com.jeeklee.loft.world.application.support.WorldFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioBans;
import com.jeeklee.loft.world.application.port.WorldMaps;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.support.RecordingOutbox;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorldActorDesignTest extends WorldActorTestBase {
    // Small fixtures deliberately differ in spawn, walls, seats and booth; no generated art coordinates.
    final FloorMap redesigned = new FloorMap(
            new FloorInfo(new FloorId("design"), 0, "studio-listening"),
            10,
            8,
            32,
            List.of(new Area(64, 0, 32, 160)),
            List.of(new WorldPoint(48, 112)),
            List.of(new Seat("new-seat", new WorldPoint(48, 144), Facing.LEFT, null)),
            List.of(),
            List.of(),
            0,
            List.of(new Area(128, 160, 64, 64)));

    WorldMaps designMaps(FloorMap next) {
        var base = maps();
        return new WorldMaps(
                base.hall(),
                base.floorTemplate(),
                base.studio(),
                Map.of(
                        "default",
                        base.studio(),
                        "listening",
                        next,
                        "recording",
                        next.withInfo(new FloorInfo(new FloorId("design"), 0, "studio-recording")),
                        "vinyl",
                        next.withInfo(new FloorInfo(new FloorId("design"), 0, "studio-vinyl")),
                        "live",
                        next.withInfo(new FloorInfo(new FloorId("design"), 0, "studio-live"))));
    }

    void setup(FloorMap next, Executor mailbox) {
        actor.stop();
        actor = new WorldActor(
                settings,
                designMaps(next),
                outbox,
                connections,
                scheduler,
                clock,
                mailbox,
                WorldMetrics.NONE,
                Runnable::run,
                true,
                StudioBans.UNAVAILABLE);
        actor.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(2)), List.of(FLOOR_2)));
    }

    StudioEntry design(String design) {
        var i = publicStudio(2).info();
        return new StudioEntry(
                new StudioInfo(
                        i.studioId(),
                        i.name(),
                        i.owner(),
                        i.locked(),
                        i.floor(),
                        i.slot(),
                        i.kind(),
                        i.plateColor(),
                        i.intro(),
                        i.photoVersion(),
                        design),
                0);
    }

    void enter(int n, String c) {
        join(n, c);
        actor.tell(new WorldCommand.EnterStudio(user(n), conn(c), "public-2", EntryGrant.NONE));
        assertThat(snapshotOf(c).studio()).isNotNull();
    }

    FloorSnapshot changed(String c) {
        return repliesTo(c).stream()
                .filter(WorldReply.StudioRedesigned.class::isInstance)
                .map(WorldReply.StudioRedesigned.class::cast)
                .toList()
                .getLast()
                .snapshot();
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "listening", "recording", "vinyl", "live"})
    void opens_each_design(String design) {
        setup(redesigned, Runnable::run);
        actor.tell(new WorldCommand.StudioChanged(design(design)));
        enter(1, "a");
        assertThat(snapshotOf("a").floor().mapId())
                .isEqualTo(!design.equals("default") ? "studio-" + design : "studio");
        actor.tell(new WorldCommand.Leave(user(1)));
    }

    @Test
    void relayout_clears_seats_and_moves_connected_away_and_disconnected_members_without_changing_scope() {
        setup(redesigned, Runnable::run);
        enter(1, "a");
        enter(2, "b");
        enter(3, "c");
        walk(1, "a", 48, 208);
        actor.tell(new WorldCommand.Sit(user(1), conn("a"), "sofa-1"));
        actor.tell(new WorldCommand.SetAway(user(2), conn("b"), true));
        actor.tell(new WorldCommand.Disconnect(user(3), conn("c")));
        var before = freshSnapshot(1, "a");
        var audience = actor.audience()
                .members(new com.jeeklee.loft.world.application.port.AudienceSpace.Room(
                        new com.jeeklee.loft.world.application.port.RoomId("public-2")));
        outbox.clear();
        actor.tell(new WorldCommand.StudioChanged(design("listening")));
        for (String c : List.of("a", "b")) {
            var snapshot = changed(c);
            assertThat(snapshot.floor().mapId()).isEqualTo("studio-listening");
            assertThat(snapshot.seq()).isEqualTo(before.seq());
            assertThat(snapshot.presences()).hasSize(3).allSatisfy(p -> {
                assertThat(p.position()).isEqualTo(redesigned.spawns().getFirst());
                assertThat(p.seated()).isFalse();
                assertThat(p.moving()).isFalse();
            });
            assertThat(outbox.receivedBy(conn(c)).getFirst()).isInstanceOf(RecordingOutbox.Direct.class);
            assertThat(eventsTo(c, FloorEvent.StudioUpdated.class)).hasSize(1);
            assertThat(repliesTo(c))
                    .noneMatch(WorldReply.StudioEntered.class::isInstance)
                    .noneMatch(WorldReply.StudioExited.class::isInstance);
        }
        assertThat(repliesTo("c")).isEmpty();
        assertThat(presenceOf(changed("a"), 2).away()).isTrue();
        assertThat(presenceOf(changed("a"), 3).away()).isTrue();
        assertThat(actor.audience()
                        .members(new com.jeeklee.loft.world.application.port.AudienceSpace.Room(
                                new com.jeeklee.loft.world.application.port.RoomId("public-2"))))
                .isEqualTo(audience);
        actor.tell(new WorldCommand.Sit(user(1), conn("a"), "sofa-1"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seated()).isFalse();
        actor.tell(new WorldCommand.Sit(user(1), conn("a"), "new-seat"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seatId()).isEqualTo("new-seat");
    }

    @Test
    void performer_uses_new_booth_and_keeps_talkback_then_returns_to_new_spawn() {
        setup(redesigned, Runnable::run);
        enter(1, "a");
        enter(2, "b");
        Facing savedFacing = presenceOf(freshSnapshot(1, "a"), 1).facing();
        actor.tell(new WorldCommand.BeginStage("public-2", "song", user(1)));
        actor.tell(new WorldCommand.TalkbackHold(user(2), conn("b"), true));
        outbox.clear();
        actor.tell(new WorldCommand.StudioChanged(design("listening")));
        assertThat(presenceOf(changed("a"), 1).position())
                .isEqualTo(Stages.boothTarget(redesigned).orElseThrow());
        assertThat(presenceOf(changed("a"), 2).position())
                .isEqualTo(redesigned.spawns().getFirst());
        assertThat(outbox.performStates()).singleElement().satisfies(s -> {
            assertThat(s.itemId()).isEqualTo("song");
            assertThat(s.talkbackEnabled()).isTrue();
            assertThat(s.talkbackUserIds()).containsExactly(user(2));
        });
        actor.tell(new WorldCommand.EndStage("public-2", "song"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position())
                .isEqualTo(redesigned.spawns().getFirst());
        assertThat(presenceOf(snapshotOf("a"), 1).facing()).isEqualTo(savedFacing);
    }

    @Test
    void no_booth_ends_stage_using_new_spawn_for_return() {
        var noBooth = new FloorMap(
                redesigned.info(),
                redesigned.columns(),
                redesigned.rows(),
                redesigned.tileSize(),
                redesigned.collisions(),
                redesigned.spawns(),
                redesigned.seats(),
                List.of(),
                List.of(),
                0);
        setup(noBooth, Runnable::run);
        enter(1, "a");
        actor.tell(new WorldCommand.BeginStage("public-2", "song", user(1)));
        outbox.clear();
        actor.tell(new WorldCommand.StudioChanged(design("listening")));
        assertThat(outbox.performStates())
                .singleElement()
                .satisfies(s -> assertThat(s.itemId()).isEmpty());
        assertThat(presenceOf(changed("a"), 1).position())
                .isEqualTo(noBooth.spawns().getFirst());
    }

    @Test
    void same_design_never_relayouts() {
        setup(redesigned, Runnable::run);
        enter(1, "a");
        var before = freshSnapshot(1, "a");
        outbox.clear();
        actor.tell(new WorldCommand.StudioChanged(design("default")));
        assertThat(repliesTo("a")).isEmpty();
        assertThat(freshSnapshot(1, "a").floor()).isEqualTo(before.floor());
        assertThat(presenceOf(snapshotOf("a"), 1).position())
                .isEqualTo(presenceOf(before, 1).position());
        actor.tell(new WorldCommand.Leave(user(1)));
    }

    @Test
    void empty_room_changes_only_doors_and_opens_with_latest_map_later() {
        setup(redesigned, Runnable::run);
        enter(1, "a");
        actor.tell(new WorldCommand.Leave(user(1)));
        outbox.clear();
        actor.tell(new WorldCommand.StudioChanged(design("listening")));
        assertThat(outbox.all()).allMatch(o -> o instanceof com.jeeklee.loft.world.application.port.FloorBroadcast);
        assertThat(outbox.broadcasts()).allMatch(b -> b.room() == null);
        enter(2, "b");
        assertThat(snapshotOf("b").floor().mapId()).isEqualTo("studio-listening");
    }

    @Test
    void queued_moves_before_change_use_old_map_and_stale_moves_after_are_corrected_by_new_wall() {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        setup(redesigned, queue::add);
        while (!queue.isEmpty()) queue.remove().run();
        join(1, "a");
        while (!queue.isEmpty()) queue.remove().run();
        actor.tell(new WorldCommand.EnterStudio(user(1), conn("a"), "public-2", EntryGrant.NONE));
        while (!queue.isEmpty()) queue.remove().run();
        clock.advance(Duration.ofSeconds(1));
        move(1, "a", 80, 48); // walkable only on old map
        actor.tell(new WorldCommand.RequestSnapshot(user(1), conn("a")));
        actor.tell(new WorldCommand.StudioChanged(design("listening")));
        while (!queue.isEmpty()) queue.remove().run();
        assertThat(presenceOf(snapshotOf("a"), 1).position()).isEqualTo(new WorldPoint(80, 48));
        assertThat(presenceOf(changed("a"), 1).position())
                .isEqualTo(redesigned.spawns().getFirst());
        clock.advance(Duration.ofSeconds(1)); // ample movement budget, rejection is the wall
        assertThat(redesigned.isBlocked(new WorldPoint(112, 112))).isFalse();
        move(1, "a", 112, 112); // walkable destination, but the new wall blocks the segment from spawn
        actor.tell(new WorldCommand.RequestSnapshot(user(1), conn("a")));
        while (!queue.isEmpty()) queue.remove().run();
        assertThat(repliesTo("a")).anyMatch(WorldReply.PositionCorrection.class::isInstance);
        assertThat(presenceOf(snapshotOf("a"), 1).position())
                .isEqualTo(redesigned.spawns().getFirst());
    }
}
