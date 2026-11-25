package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.model.common.UploadId;

/** Where a queue item's audio comes from. */
public enum ItemSource {
    /** An uploaded mp3; {@code sourceRef} is its {@link UploadId}. */
    UPLOAD,
    /** A public SoundCloud track; sourceRef is its numeric id. */
    SOUNDCLOUD;

    public static ItemSource of(String value) {
        try {
            String normalized = value.trim();
            // Preserve Jackson's pre-refactor enum binding, including ordinal coercion.
            if (!normalized.isEmpty() && normalized.charAt(0) >= '0' && normalized.charAt(0) <= '9') {
                if (normalized.length() > 1 && normalized.charAt(0) == '0') {
                    throw new IllegalArgumentException("non-canonical enum ordinal");
                }
                int index = Integer.parseInt(normalized);
                if (index >= 0 && index < values().length) return values()[index];
                throw new IllegalArgumentException("unknown enum ordinal");
            }
            return valueOf(normalized);
        } catch (IllegalArgumentException e) {
            throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                    com.jeeklee.loft.shared.exception.CommonErrorCode.INVALID_REQUEST);
        }
    }
}
