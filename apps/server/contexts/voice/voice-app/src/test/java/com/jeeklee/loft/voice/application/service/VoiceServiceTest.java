package com.jeeklee.loft.voice.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.voice.application.dto.VoiceToken;
import com.jeeklee.loft.voice.application.port.VoiceDirectory;
import com.jeeklee.loft.voice.domain.model.room.VoiceParticipant;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class VoiceServiceTest {

    static final String LUNA = "01890a5d-ac96-774b-bcce-b302099a8057";

    final List<String> issued = new ArrayList<>();
    final List<String> removed = new ArrayList<>();
    final VoiceService service = new VoiceService(
            new FakeDirectory(Map.of(LUNA, "루나")),
            (VoiceRoom room, VoiceParticipant p) -> {
                issued.add(room.name() + "|" + p.identity() + "|" + p.name());
                return new VoiceToken("jwt", "ws://lk");
            },
            (room, identity) -> removed.add(room.name() + "|" + identity));

    @Test
    void issuesATokenForTheBuildingRoomWithTheNicknameName() {
        VoiceToken token = service.issueToken(LUNA);

        assertThat(token).isEqualTo(new VoiceToken("jwt", "ws://lk"));
        assertThat(issued).containsExactly("loft-loft|" + LUNA + "|루나");
    }

    @Test
    void anAccountWithoutAProfileIsUnauthenticated() {
        assertThatThrownBy(() -> service.issueToken("01890a5d-ac96-774b-bcce-b302099a8058"))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode().getCode())
                .isEqualTo("COM-401");
        assertThat(issued).isEmpty();
    }

    @Test
    void aDeletedUserIsRemovedFromTheBuildingRoom() {
        service.removeDeletedUser(LUNA);

        assertThat(removed).containsExactly("loft-loft|" + LUNA);
    }

    @Test
    void theTokenNeverAppearsInToString() {
        assertThat(new VoiceToken("secret.jwt.value", "ws://lk").toString())
                .doesNotContain("secret.jwt.value")
                .contains("ws://lk");
    }

    record FakeDirectory(Map<String, String> names) implements VoiceDirectory {
        @Override
        public String worldId() {
            return "loft";
        }

        @Override
        public Optional<String> displayName(String userId) {
            return Optional.ofNullable(names.get(userId));
        }
    }
}
