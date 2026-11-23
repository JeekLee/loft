package com.jeeklee.loft.voice.domain.model;

import com.jeeklee.loft.voice.domain.model.room.VoiceParticipant;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class VoiceRoomTest {

    @Test
    void theRoomOfAWorldIsLoftDashWorldId() {
        assertThat(VoiceRoom.ofWorld("loft").name()).isEqualTo("loft-loft");
    }

    @Test
    void blankNamesAreRefused() {
        assertThatThrownBy(() -> VoiceRoom.ofWorld(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VoiceRoom("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VoiceParticipant("", "루나")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VoiceParticipant("id", " ")).isInstanceOf(IllegalArgumentException.class);
    }
}
