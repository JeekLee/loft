package com.jeeklee.loft.playback.domain.model.channel;

/** Who inside an allocated studio may reorder or modify other members' items. */
public enum QueuePolicy {
    ANYONE,
    OWNER_AND_REGULARS;

    public static QueuePolicy of(String value) {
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
