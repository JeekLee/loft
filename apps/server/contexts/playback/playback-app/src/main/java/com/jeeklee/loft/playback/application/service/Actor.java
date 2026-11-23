package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.util.Objects;

/**
 * Who calls a use case, as the HTTP layer knows them (M5 P5): the signed-in user, their display name now (the
 * adder name snapshot, ruling R17) and whether their stored role is admin (KI-005: read again per request).
 */
public record Actor(MemberId id, String name, boolean admin) {

    public Actor {
        Objects.requireNonNull(id, "id");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
    }
}
