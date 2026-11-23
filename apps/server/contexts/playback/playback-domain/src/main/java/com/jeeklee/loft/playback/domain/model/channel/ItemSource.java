package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.playback.domain.model.common.UploadId;

/** Where a queue item's audio comes from. */
public enum ItemSource {
    /** An uploaded mp3; {@code sourceRef} is its {@link UploadId}. */
    UPLOAD,
    /** A public SoundCloud track; sourceRef is its numeric id. */
    SOUNDCLOUD
}
