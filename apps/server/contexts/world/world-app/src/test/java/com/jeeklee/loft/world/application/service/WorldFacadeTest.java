package com.jeeklee.loft.world.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldInput;
import com.jeeklee.loft.world.application.port.*;
import java.util.ArrayList;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldFacadeTest {
    @Test
    void preparationParsesBeforeEnqueueAndTheHandleReusesTheParsedCommand() {
        var sent = new ArrayList<WorldCommand>();
        WorldExecution execution = new WorldExecution() {
            public void tell(WorldCommand command) {
                sent.add(command);
            }

            public boolean offer(WorldCommand command) {
                sent.add(command);
                return true;
            }

            public AudienceDirectory audience() {
                throw new UnsupportedOperationException();
            }

            public OccupancyFeed occupancy() {
                throw new UnsupportedOperationException();
            }

            public RoomMembership roomMembership() {
                throw new UnsupportedOperationException();
            }

            public String worldId() {
                return "loft";
            }
        };
        var facade = new WorldFacade(execution);
        var profile = new WorldInput.ProfileData("name", "0001", "skin", "hair", "color", "outfit", "accessory");
        assertThatThrownBy(() -> facade.prepare(new WorldInput.Join("invalid", profile, "socket", Set.of())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> facade.prepare(new WorldInput.Join(
                        "0190a3b2-0000-7000-8000-000000000001", profile, "socket", Set.of("invalid"))))
                .isInstanceOf(IllegalArgumentException.class);
        var prepared = facade.prepare(new WorldInput.Join(
                "0190a3b2-0000-7000-8000-000000000001",
                profile,
                "socket",
                Set.of("0190a3b2-0000-7000-8000-000000000002")));
        assertThat(sent).isEmpty();
        assertThat(prepared.offer()).isTrue();
        prepared.tell();
        assertThat(sent).hasSize(2);
        assertThat(sent.get(0)).isSameAs(sent.get(1));
        var join = (WorldCommand.Join) sent.getFirst();
        assertThat(join.blocked()).extracting(id -> id.value()).containsExactly("0190a3b2-0000-7000-8000-000000000002");
    }
}
