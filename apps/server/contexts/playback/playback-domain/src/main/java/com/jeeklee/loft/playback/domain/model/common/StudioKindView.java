package com.jeeklee.loft.playback.domain.model.common;

/** A studio's kind as playback's permissions see it (the studio BC's {@code StudioKind}, converted by value). */
public enum StudioKindView {
    /** One of the ground floor's public studios: an item belongs to whoever added it (and the admins). */
    PUBLIC,
    /** A user's studio: everyone inside may change the queue. */
    ALLOCATED
}
