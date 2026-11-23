package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_A;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_B;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.Whereabouts;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** M3 V5: the report context asks the actor where people are, answered on the actor thread through a future. */
class WorldActorLocateTest extends WorldActorTestBase {

    private Map<ParticipantId, Whereabouts> locate(ParticipantId... who) {
        CompletableFuture<Map<ParticipantId, Whereabouts>> answer = new CompletableFuture<>();
        actor.tell(new WorldCommand.Locate(Set.of(who), answer));
        assertThat(answer).as("answered by the command itself").isDone();
        return answer.join();
    }

    @Test
    void answers_the_floor_and_feet_of_everyone_asked_for_who_is_in_the_world() {
        join(1, "a");
        join(2, "b");

        Map<ParticipantId, Whereabouts> found = locate(user(1), user(2), user(9));

        assertThat(found).containsOnlyKeys(user(1), user(2));
        assertThat(found.get(user(1))).isEqualTo(new Whereabouts(FLOOR_1, null, SPAWN_A, true, false));
        assertThat(found.get(user(2))).isEqualTo(new Whereabouts(FLOOR_1, null, SPAWN_B, true, false));
    }

    @Test
    void follows_the_elevator_and_keeps_someone_in_the_disconnect_grace() {
        join(1, "a");
        walk(1, "a", 32, 224);
        actor.tell(new WorldCommand.UseElevator(user(1), conn("a"), FLOOR_2));
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));

        assertThat(locate(user(1)).get(user(1)).floor()).isEqualTo(FLOOR_2);
        assertThat(locate(user(1)).get(user(1)).connected()).isFalse();
    }

    @Test
    void reports_explicit_away_and_reconnection() {
        join(1, "a");
        actor.tell(new WorldCommand.SetAway(user(1), conn("a"), true));
        assertThat(locate(user(1)).get(user(1)).away()).isTrue();
        assertThat(locate(user(1)).get(user(1)).connected()).isTrue();
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        join(1, "a2");
        assertThat(locate(user(1)).get(user(1)).connected()).isTrue();
    }

    @Test
    void someone_who_left_is_not_found() {
        join(1, "a");
        actor.tell(new WorldCommand.Leave(user(1)));

        assertThat(locate(user(1))).isEmpty();
    }

    @Test
    void sends_nothing_to_anyone() {
        join(1, "a");
        outbox.clear();

        locate(user(1));

        assertThat(outbox.all()).isEmpty();
    }
}
