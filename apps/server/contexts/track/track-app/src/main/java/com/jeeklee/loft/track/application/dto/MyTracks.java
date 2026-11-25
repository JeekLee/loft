package com.jeeklee.loft.track.application.dto;

import java.util.List;
import lombok.NonNull;

/** A person's uploads, newest first, with what they use of their quota. */
public record MyTracks(@NonNull List<TrackView> items, long usedBytes, long limitBytes) {

    public MyTracks {
        items = List.copyOf(items);
    }
}
