package com.jeeklee.loft.gathering.domain.model.common;

import java.util.*;

/** Gathering's reference to an identity member; no cross-BC aggregate reference. */
public record MemberId(UUID value) {
    public MemberId {
        Objects.requireNonNull(value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
