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
            try {
                int ordinal = Integer.parseInt(normalized);
                // Integer tokens were normalized during binding; quoted ordinals must be canonical.
                if (!Integer.toString(ordinal).equals(normalized) || ordinal < 0 || ordinal >= values().length) {
                    throw new IllegalArgumentException("unknown enum ordinal");
                }
                return values()[ordinal];
            } catch (NumberFormatException e) {
                return valueOf(normalized);
            }
        } catch (IllegalArgumentException e) {
            throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                    com.jeeklee.loft.shared.exception.CommonErrorCode.INVALID_REQUEST);
        }
    }
}
