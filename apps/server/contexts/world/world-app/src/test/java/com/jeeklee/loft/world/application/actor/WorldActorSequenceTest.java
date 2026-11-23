package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldActorSequenceTest extends WorldActorTestBase {

    private void busyScenario() {
        join(1, "a");
        join(2, "b");
        join(3, "c");
        walk(1, "a", 48, 150);
        move(2, "b", 80, 60);
        tick();
        walk(2, "b", 60, 100);
        actor.tell(new WorldCommand.Sit(user(2), conn("b"), "stool-2"));
        join(4, "d"); // joins mid-way: gets a snapshot, then only later events
        walk(3, "c", 32, 224);
        actor.tell(new WorldCommand.UseElevator(user(3), conn("c"), FLOOR_2));
        actor.tell(new WorldCommand.SendChat(user(1), conn("a"), "hello"));
        actor.tell(new WorldCommand.SendEmote(user(4), conn("d"), EmoteKind.CLAP));
        advance(Duration.ofSeconds(1));
        move(2, "b", 60, 100); // stands up first
        move(4, "d", 60, 60);
        actor.tell(new WorldCommand.UpdateProfile(user(1), profile("renamed")));
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        advance(Duration.ofMinutes(11)); // b's away grace expires
        join(5, "e");
        walk(3, "c", 40, 210);
        tick();
    }

    @Test
    void seqIsStrictlyIncreasingWithoutGapsPerFloorAndIndependentBetweenFloors() {
        busyScenario();

        for (FloorId floor : List.of(FLOOR_1, FLOOR_2)) {
            List<Long> seqs = outbox.broadcasts().stream()
                    .filter(b -> b.floor().equals(floor) && b.event().sequenced())
                    .map(FloorBroadcast::seq)
                    .toList();
            assertThat(seqs).isNotEmpty();
            for (int i = 0; i < seqs.size(); i++) {
                assertThat(seqs.get(i)).as("floor %s event %d", floor, i).isEqualTo(i + 1L);
            }
        }
    }

    @Test
    void bubblesAndEmotesTakeNoFloorSeq() {
        busyScenario();

        List<FloorBroadcast> unsequenced =
                outbox.broadcasts().stream().filter(b -> !b.event().sequenced()).toList();
        assertThat(unsequenced)
                .extracting(b -> (Object) b.event().getClass())
                .containsExactly(FloorEvent.ChatBubble.class, FloorEvent.EmoteShown.class);
        assertThat(unsequenced).allSatisfy(b -> assertThat(b.seq()).isZero());
    }

    @Test
    void aSnapshotEqualsTheStateAndCarriesTheFloorsCurrentSeq() {
        busyScenario();

        FloorSnapshot snapshot = freshSnapshot(1, "a");

        assertThat(snapshot.seq()).isEqualTo(lastSeq(FLOOR_1));
        assertThat(snapshot.presences()).extracting(p -> p.userId()).containsExactly(user(1), user(4), user(5));
        assertThat(presenceOf(snapshot, 1).position()).isEqualTo(new WorldPoint(48, 150));
        assertThat(presenceOf(snapshot, 1).profile()).isEqualTo(profile("renamed"));
        assertThat(presenceOf(snapshot, 4).position()).isEqualTo(new WorldPoint(60, 60));
        FloorSnapshot second = freshSnapshot(3, "c");
        assertThat(second.floor().id()).isEqualTo(FLOOR_2);
        assertThat(second.seq()).isEqualTo(lastSeq(FLOOR_2));
        assertThat(presenceOf(second, 3).position()).isEqualTo(new WorldPoint(40, 210));
    }

    @Test
    void snapshotPlusLaterEventsReconstructTheStateWithNoGapOrDuplicate() {
        busyScenario();

        for (String[] who : new String[][] {{"1", "a"}, {"4", "d"}, {"5", "e"}, {"3", "c"}}) {
            ClientMirror mirror = ClientMirror.replay(outbox.receivedBy(conn(who[1])));
            FloorSnapshot truth = freshSnapshot(Integer.parseInt(who[0]), who[1]);
            assertThat(mirror.people()).as("client %s", who[1]).isEqualTo(ClientMirror.stateOf(truth));
        }
    }
}
