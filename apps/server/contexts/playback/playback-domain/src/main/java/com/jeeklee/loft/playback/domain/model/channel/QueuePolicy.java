package com.jeeklee.loft.playback.domain.model.channel;

/** Who inside an allocated studio may reorder or modify other members' items. */
public enum QueuePolicy {
    ANYONE,
    OWNER_AND_REGULARS
}
