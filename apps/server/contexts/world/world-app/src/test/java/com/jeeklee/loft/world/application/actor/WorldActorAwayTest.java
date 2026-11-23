package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class WorldActorAwayTest extends WorldActorTestBase {
    @Test
    void disconnectBroadcastsAwayThenLeavesExactlyOnceAfterTenMinutes() {
        join(1, "a");
        join(2, "b");
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).away()).isTrue();
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).hasSize(1);
        advance(Duration.ofMinutes(9));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
        advance(Duration.ofMinutes(2));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class))
                .containsExactly(new FloorEvent.PresenceLeft(user(2), LeaveReason.DISCONNECTED));
        advance(Duration.ofMinutes(10));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).hasSize(1);
    }

    @Test
    void connectedAwayKeepsVoiceButSocketLossFailsClosedAndResumeRestoresIt() {
        join(1, "a");
        join(2, "b");
        advance(Duration.ofMillis(200));
        outbox.clear();
        actor.tell(new WorldCommand.SetAway(user(2), conn("b"), true));
        advance(Duration.ofMillis(200));
        assertThat(outbox.audibleSets()).isEmpty();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        advance(Duration.ofMillis(200));
        assertThat(outbox.audibleSetsOf(user(1)))
                .last()
                .satisfies(set -> assertThat(set.audible()).isEmpty());
        join(2, "b2");
        advance(Duration.ofMillis(200));
        assertThat(outbox.audibleSetsOf(user(1)))
                .last()
                .satisfies(set -> assertThat(set.audible()).containsExactly(user(2)));
        assertThat(presenceOf(snapshotOf("b2"), 2).away()).isFalse();
        assertThat(eventsTo("a", FloorEvent.PresenceJoined.class)).isEmpty();
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
    }

    @Test
    void awayMovementAndProfileUpdateKeepAwayAndSeqIsContinuous() {
        join(1, "a");
        join(2, "b");
        long baseline = freshSnapshot(1, "a").seq();
        outbox.clear();
        actor.tell(new WorldCommand.SetAway(user(2), conn("b"), true));
        walk(2, "b", 90, 48);
        actor.tell(new WorldCommand.UpdateProfile(
                user(2), com.jeeklee.loft.world.application.support.WorldFixtures.profile("renamed")));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).away()).isTrue();
        var sequenced =
                outbox.broadcasts().stream().filter(b -> b.event().sequenced()).toList();
        for (int i = 0; i < sequenced.size(); i++)
            assertThat(sequenced.get(i).seq()).isEqualTo(baseline + i + 1);
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class))
                .allSatisfy(e -> assertThat(e.away()).isTrue());
    }

    @Test
    void connectedAwayNeverExpiresAndOnlyTheCurrentSocketCanChangeIt() {
        join(1, "a");
        actor.tell(new WorldCommand.SetAway(user(1), conn("a"), true));
        advance(Duration.ofMinutes(11));
        actor.tell(new WorldCommand.SetAway(user(1), conn("old"), false));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).away()).isTrue();
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
    }

    @Test
    void connectedAwayIsIdempotentAndChatDoesNotClearIt() {
        join(1, "a");
        join(2, "b");
        outbox.clear();
        actor.tell(new WorldCommand.SetAway(user(2), conn("b"), true));
        actor.tell(new WorldCommand.SetAway(user(2), conn("b"), true));
        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "hello"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).away()).isTrue();
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).hasSize(1);
        actor.tell(new WorldCommand.SetAway(user(2), conn("b"), false));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).away()).isFalse();
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).hasSize(2);
    }
}
