package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Blocks arrive with the Join (review V5 I1): one mailbox entry, so nothing the actor does between "blocks set" and
 * "member joined" (a grace expiry in the periodic check) can erase them. Blocks of someone not in the world are not
 * kept (review V5 Minor 2): their next Join brings them.
 */
class WorldActorBlocksTest extends WorldActorTestBase {

    private void joinWithBlocks(int user, String connection, ParticipantId... blocked) {
        actor.tell(new WorldCommand.Join(user(user), profile("u" + user), conn(connection), Set.of(blocked)));
    }

    private boolean bubbleReached(String connection) {
        return outbox.eventsTo(conn(connection)).stream().anyMatch(FloorEvent.ChatBubble.class::isInstance);
    }

    @Test
    void a_reconnect_after_the_grace_expired_still_carries_the_joiners_blocks() {
        joinWithBlocks(1, "a", user(2));
        join(2, "b");
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        // The periodic check ends the grace: user 1 leaves and the actor forgets their blocks ...
        advance(settings.grace().plus(settings.checkPeriod()).plus(Duration.ofSeconds(1)));
        // ... and the reconnect lands right after it, with the blocks it read inside the same command.
        joinWithBlocks(1, "a2", user(2));
        outbox.clear();

        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "hi"));

        assertThat(bubbleReached("b")).isTrue();
        assertThat(bubbleReached("a2"))
                .as("the blocker gets no bubble from the blocked user")
                .isFalse();
    }

    @Test
    void a_join_with_blocks_replaces_what_the_actor_held_and_a_join_without_keeps_it() {
        joinWithBlocks(1, "a", user(2));
        join(2, "b");
        actor.tell(new WorldCommand.Join(user(1), profile("u1"), conn("a"))); // no blocks: keeps them
        outbox.clear();
        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "hi"));
        assertThat(bubbleReached("a")).isFalse();

        joinWithBlocks(1, "a"); // re-read: nobody blocked any more
        outbox.clear();
        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "hi again"));
        assertThat(bubbleReached("a")).isTrue();
    }

    @Test
    void blocks_of_someone_not_in_the_world_are_not_kept() {
        actor.tell(new WorldCommand.AddBlock(user(1), user(2)));
        actor.tell(new WorldCommand.SetBlocks(user(3), Set.of(user(2))));

        assertThat(actor.blockersHeld()).isZero();
    }

    @Test
    void a_join_refused_for_capacity_keeps_no_blocks() {
        for (int i = 1; i <= settings.capacity(); i++) {
            join(i, "c" + i);
        }
        int held = actor.blockersHeld();

        joinWithBlocks(settings.capacity() + 1, "late", user(1));

        assertThat(outbox.lastReplyTo(conn("late"))).isEqualTo(new WorldReply.Rejected(WorldErrorCode.WORLD_FULL));
        assertThat(actor.blockersHeld()).isEqualTo(held);
    }
}
