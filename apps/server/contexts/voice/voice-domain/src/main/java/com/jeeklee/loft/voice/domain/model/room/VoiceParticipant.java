package com.jeeklee.loft.voice.domain.model.room;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/**
 * Who joins a voice room (Ruling R14).
 *
 * @param identity the LiveKit participant identity: the user's id as a string (= world {@code ParticipantId}), so the
 *     web can match a LiveKit participant to an avatar and to {@code VoiceAudibleSet} ids
 * @param name the nickname name without the tag, shown by LiveKit tools only (the web draws names from the world)
 */
@CheckReturnValue
public record VoiceParticipant(
        @NonNull String identity, @NonNull String name) {

    public VoiceParticipant {
        if (identity.isBlank()) {
            throw new IllegalArgumentException("identity must not be blank");
        }
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
    }
}
