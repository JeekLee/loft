package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every command the actor handles is timed (W9 load smoke: the 20 Hz tick's duration), even one that throws. */
class WorldActorMetricsTest extends WorldActorTestBase {

    private final List<String> events = new ArrayList<>();

    private final WorldMetrics metrics = command -> {
        String kind = command.getClass().getSimpleName();
        events.add("start " + kind);
        return () -> events.add("stop " + kind);
    };

    @BeforeEach
    void startMeasuredActor() {
        actor.stop();
        actor = new WorldActor(
                settings, WorldFixtures.maps(), outbox, connections, scheduler, clock, Runnable::run, metrics);
        actor.start();
    }

    @Test
    void timesEachCommandAroundItsHandlingAndTheTick() {
        actor.tell(new WorldCommand.Join(user(1), profile("u1"), conn("a")));
        tick();

        assertThat(events).containsExactly("start Join", "stop Join", "start Tick", "stop Tick");
    }

    @Test
    void stopsTheSampleWhenHandlingThrows() {
        WorldOutbox broken = new WorldOutbox() {
            @Override
            public void reply(ConnectionId to, WorldReply reply) {
                throw new IllegalStateException("broken outbox");
            }

            @Override
            public void broadcast(FloorBroadcast broadcast) {
                throw new IllegalStateException("broken outbox");
            }

            @Override
            public void performState(com.jeeklee.loft.world.application.port.PerformState state) {}

            @Override
            public void stageChanged(com.jeeklee.loft.world.application.port.StageChange change) {}

            @Override
            public void audibleSet(com.jeeklee.loft.world.application.port.AudibleSet update) {
                throw new IllegalStateException("broken outbox");
            }
        };
        WorldActor failing = new WorldActor(
                settings, WorldFixtures.maps(), broken, connections, scheduler, clock, Runnable::run, metrics);

        failing.tell(new WorldCommand.Join(user(1), profile("u1"), conn("a")));

        assertThat(events).containsExactly("start Join", "stop Join");
    }
}
