package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.presence.ChatText;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorldActorChatEmoteTest extends WorldActorTestBase {

    @BeforeEach
    void setUp() {
        join(1, "a");
        join(2, "b");
        join(3, "up");
        walk(3, "up", 32, 224);
        actor.tell(new WorldCommand.UseElevator(user(3), conn("up"), FLOOR_2));
        outbox.clear();
    }

    private void chat(int user, String connection, String text) {
        actor.tell(new WorldCommand.SendChat(user(user), conn(connection), text));
    }

    private void emote(int user, String connection, EmoteKind kind) {
        actor.tell(new WorldCommand.SendEmote(user(user), conn(connection), kind));
    }

    @Test
    void aBubbleIsTrimmedAndReachesEveryoneOnTheFloorIncludingTheSender() {
        chat(1, "a", "  hello  ");

        FloorEvent.ChatBubble bubble = new FloorEvent.ChatBubble(user(1), new ChatText("hello"), clock.instant());
        assertThat(eventsTo("a")).containsExactly(bubble);
        assertThat(eventsTo("b")).containsExactly(bubble);
    }

    @Test
    void aBubbleNeverReachesAnotherFloor() {
        chat(1, "a", "hello");
        chat(3, "up", "from two");

        assertThat(eventsTo("up", FloorEvent.ChatBubble.class))
                .extracting(b -> b.userId())
                .containsExactly(user(3));
        assertThat(eventsTo("b", FloorEvent.ChatBubble.class))
                .extracting(b -> b.userId())
                .containsExactly(user(1));
    }

    @Test
    void someoneWhoJoinsLaterNeverSeesEarlierBubbles() {
        chat(1, "a", "before you came");

        join(4, "late");
        actor.tell(new WorldCommand.RequestSnapshot(user(4), conn("late")));

        assertThat(eventsTo("late", FloorEvent.ChatBubble.class)).isEmpty();
        // The snapshot type has no place for bubbles; the people in it are all it carries.
        assertThat(snapshotOf("late").presences()).hasSize(3);
    }

    @Test
    void anEmptyOrTooLongBubbleIsRejected() {
        chat(1, "a", "   ");
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.INVALID_CHAT));
        chat(1, "a", "x".repeat(81));
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.INVALID_CHAT));
        assertThat(outbox.broadcasts()).isEmpty();
    }

    @Test
    void chatIsLimitedToTwoPerSecond() {
        chat(1, "a", "1");
        advance(Duration.ofMillis(100));
        chat(1, "a", "2");
        chat(1, "a", "3");

        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        assertThat(eventsTo("b", FloorEvent.ChatBubble.class)).hasSize(2);

        advance(Duration.ofMillis(901)); // the first message left the 1 s window
        chat(1, "a", "4");
        assertThat(eventsTo("b", FloorEvent.ChatBubble.class)).hasSize(3);
        chat(1, "a", "5");
        assertThat(eventsTo("b", FloorEvent.ChatBubble.class)).hasSize(3);
    }

    @Test
    void theChatLimitIsPerUser() {
        chat(1, "a", "1");
        chat(1, "a", "2");
        chat(2, "b", "mine");

        assertThat(eventsTo("a", FloorEvent.ChatBubble.class)).hasSize(3);
    }

    @Test
    void emotesAreLimitedToThreePerSecondAndStayOnTheFloor() {
        emote(1, "a", EmoteKind.THUMBS_UP);
        emote(1, "a", EmoteKind.HEART);
        emote(1, "a", EmoteKind.MUSIC);
        emote(1, "a", EmoteKind.CLAP);

        assertThat(eventsTo("b"))
                .containsExactly(
                        new FloorEvent.EmoteShown(user(1), EmoteKind.THUMBS_UP),
                        new FloorEvent.EmoteShown(user(1), EmoteKind.HEART),
                        new FloorEvent.EmoteShown(user(1), EmoteKind.MUSIC));
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        assertThat(eventsTo("up")).isEmpty();

        advance(Duration.ofSeconds(1));
        emote(1, "a", EmoteKind.CLAP);
        assertThat(eventsTo("b")).last().isEqualTo(new FloorEvent.EmoteShown(user(1), EmoteKind.CLAP));
    }
}
