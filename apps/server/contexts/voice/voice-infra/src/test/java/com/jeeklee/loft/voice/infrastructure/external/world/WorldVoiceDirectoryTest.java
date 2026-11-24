package com.jeeklee.loft.voice.infrastructure.external.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WorldVoiceDirectoryTest {

    static final String LUNA = "01890a5d-ac96-774b-bcce-b302099a8057";

    final WorldVoiceDirectory directory = new WorldVoiceDirectory(
            participant -> Optional.ofNullable(
                    Map.of(new ParticipantId(LUNA), new Profile("루나", "0427", new Appearance("s", "h", "c", "o", "a")))
                            .get(participant)),
            com.jeeklee.loft.world.application.dto.WorldSettings.defaults().worldId());

    @Test
    void theWorldIsTheOneTheActorRuns() {
        assertThat(directory.worldId()).isEqualTo("loft");
    }

    @Test
    void theNameIsTheNicknameNameWithoutTheTag() {
        assertThat(directory.displayName(LUNA)).contains("루나");
    }

    @Test
    void unknownOrMalformedIdsHaveNoName() {
        assertThat(directory.displayName("01890a5d-ac96-774b-bcce-b302099a8058"))
                .isEmpty();
        assertThat(directory.displayName("not-a-uuid")).isEmpty();
    }
}
