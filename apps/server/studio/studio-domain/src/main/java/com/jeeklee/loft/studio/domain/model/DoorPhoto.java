package com.jeeklee.loft.studio.domain.model;

import java.util.Objects;

/** Sanitized image object; the studio retains its version counter even when this value is absent. */
public record DoorPhoto(String key, long version) {
    public static final int SIZE = 20;
    public static final int MAX_BYTES = 16 * 1024;

    public DoorPhoto {
        Objects.requireNonNull(key, "key");
        if (version < 1) throw new IllegalArgumentException("Photo version must be positive");
    }
}
