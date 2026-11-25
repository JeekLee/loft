package com.jeeklee.loft.voice.domain.model.room;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/**
 * A LiveKit room. One building (world) is one room (ADR-0005, Ruling R14): {@code loft-<worldId>}.
 *
 * @param name the LiveKit room name
 */
@CheckReturnValue
public record VoiceRoom(@NonNull String name) {

    static final String PREFIX = "loft-";

    public VoiceRoom {
        if (name.isBlank()) {
            throw new IllegalArgumentException("room name must not be blank");
        }
    }

    /** The room of a world: {@code loft-<worldId>}. */
    public static VoiceRoom ofWorld(String worldId) {
        if (worldId.isBlank()) {
            throw new IllegalArgumentException("worldId must not be blank");
        }
        return new VoiceRoom(PREFIX + worldId);
    }
}
