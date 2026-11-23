package com.jeeklee.loft.playback.domain.model.channel;

/** How a channel uses its items: a studio's queue drops what it played, the hall's playlist loops. */
public enum ChannelKind {
    /** A studio: played items are deleted. */
    QUEUE,
    /** The ground-floor hall: items stay, a cursor walks them and wraps after the last one. */
    PLAYLIST
}
