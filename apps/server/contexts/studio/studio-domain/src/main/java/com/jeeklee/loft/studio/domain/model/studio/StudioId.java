package com.jeeklee.loft.studio.domain.model.studio;

import lombok.NonNull;

/**
 * Identity of a {@link Studio}: a new UUID v7 string for every allocation (a slot allocated again after a revoke
 * gets a new id), or the fixed {@code public-1}/{@code public-2} for the ground floor's public studios.
 */
public record StudioId(@NonNull String value) {

    public static final int MAX_LENGTH = 36;

    public StudioId {
        if (value.isBlank() || value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("StudioId must be 1-" + MAX_LENGTH + " characters");
        }
    }

    /** The fixed id of public studio {@code n} on the ground floor (its door {@code public-studio:n}). */
    public static StudioId publicStudio(int n) {
        return new StudioId("public-" + n);
    }

    @Override
    public String toString() {
        return value;
    }
}
