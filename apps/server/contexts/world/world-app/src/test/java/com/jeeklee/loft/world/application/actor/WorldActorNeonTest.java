package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.studio.NeonSign;
import com.jeeklee.loft.world.domain.model.studio.StudioNeon;

import static com.jeeklee.loft.world.application.support.WorldFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldActorNeonTest extends WorldActorTestBase {
    private void startNeon() {
        actor.stop();
        actor = new WorldActor(
                settings,
                com.jeeklee.loft.world.application.support.WorldFixtures.maps(),
                outbox,
                connections,
                scheduler,
                clock,
                Runnable::run,
                true);
        actor.start();
    }

    @Test
    void publicStudioBroadcastUsesHallSequenceAndSnapshotAndRemovalClearsIt() {
        startNeon();
        actor.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(1)), List.of(FLOOR_2)));
        join(1, "hall");
        long before = lastSeq(FLOOR_1);
        outbox.clear();
        actor.tell(new WorldCommand.SetStudioSign("public-1", NeonSign.LISTEN));
        assertThat(outbox.broadcasts()).singleElement().satisfies(b -> {
            assertThat(b.floor()).isEqualTo(FLOOR_1);
            assertThat(b.seq()).isEqualTo(before + 1);
            assertThat(b.event())
                    .isEqualTo(new FloorEvent.StudioNeonChanged(new StudioNeon("public-1", NeonSign.LISTEN)));
        });
        assertThat(freshSnapshot(1, "hall").neons()).containsExactly(new StudioNeon("public-1", NeonSign.LISTEN));
        outbox.clear();
        actor.tell(new WorldCommand.SetStudioSign("public-1", NeonSign.LISTEN));
        assertThat(outbox.broadcasts()).isEmpty();
        actor.tell(new WorldCommand.LoadDirectory(List.of(), List.of(FLOOR_2)));
        assertThat(eventsTo("hall", FloorEvent.StudioNeonChanged.class))
                .containsExactly(new FloorEvent.StudioNeonChanged(new StudioNeon("public-1", NeonSign.OFF)));
        assertThat(freshSnapshot(1, "hall").neons()).isEmpty();
        actor.tell(new WorldCommand.SetStudioSign("public-1", NeonSign.LIVE));
        assertThat(freshSnapshot(1, "hall").neons()).isEmpty();
    }

    @Test
    void allocatedStudioBroadcastUsesItsDoorFloorAndRoomSnapshotIsEmpty() {
        startNeon();
        var studio = studio("neon", 2, 2, user(1));
        actor.tell(new WorldCommand.LoadDirectory(List.of(studio), List.of(FLOOR_2)));
        join(1, "hall");
        outbox.clear();
        actor.tell(new WorldCommand.SetStudioSign("neon", NeonSign.LIVE));
        assertThat(outbox.broadcasts()).singleElement().satisfies(b -> {
            assertThat(b.floor()).isEqualTo(FLOOR_2);
            assertThat(b.seq()).isGreaterThanOrEqualTo(1);
        });
        assertThat(eventsTo("hall", FloorEvent.StudioNeonChanged.class)).isEmpty();
        assertThat(freshSnapshot(1, "hall").neons()).isEmpty();
        walk(1, "hall", 48, 176);
        advance(java.time.Duration.ofSeconds(1));
        actor.tell(new WorldCommand.UseElevator(user(1), conn("hall"), FLOOR_2));
        assertThat(freshSnapshot(1, "hall").neons()).containsExactly(new StudioNeon("neon", NeonSign.LIVE));
        actor.tell(new WorldCommand.EnterStudio(
                user(1), conn("hall"), "neon", com.jeeklee.loft.world.application.command.EntryGrant.NONE));
        assertThat(freshSnapshot(1, "hall").studio()).isNotNull();
        assertThat(freshSnapshot(1, "hall").neons()).isEmpty();
    }

    @Test
    void disabledFlagLeavesSnapshotsEmptyAndEmitsNothing() {
        actor.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(1)), List.of(FLOOR_2)));
        join(1, "hall");
        outbox.clear();
        actor.tell(new WorldCommand.SetStudioSign("public-1", NeonSign.LIVE));
        assertThat(outbox.broadcasts()).isEmpty();
        assertThat(freshSnapshot(1, "hall").neons()).isEmpty();
    }
}
