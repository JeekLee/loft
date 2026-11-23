package com.jeeklee.loft.library.application.service;

import java.util.List;

/** A person's uploads, newest first, with what they use of their quota. */
public record MyTracks(List<TrackView> items, long usedBytes, long limitBytes) {

    public MyTracks {
        items = List.copyOf(items);
    }
}
