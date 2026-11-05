package com.jeeklee.loft.playback.domain.model;

/** Where a queue item's audio comes from. */
public enum ItemSource {
    /** A YouTube video; {@code sourceRef} is its {@link VideoId}. */
    YOUTUBE,
    /** An uploaded mp3; {@code sourceRef} is its {@link UploadId}. */
    UPLOAD,
    /** A public SoundCloud track; sourceRef is its numeric id. */
    SOUNDCLOUD
}
