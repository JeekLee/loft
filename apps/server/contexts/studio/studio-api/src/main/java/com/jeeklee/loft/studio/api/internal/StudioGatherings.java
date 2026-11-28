package com.jeeklee.loft.studio.api.internal;

import org.jspecify.annotations.Nullable;

public interface StudioGatherings {
    Visit studioToVisit(String id);

    record Visit(
            @Nullable String studioId,
            @Nullable String refusalCode,
            @Nullable String refusalMessage,
            @Nullable String refusalType) {}
}
