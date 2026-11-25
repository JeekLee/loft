package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Parses boundary values before calling the proxied transactional StudioEaselQueries. */
@Service
@RequiredArgsConstructor
public class StudioEaselPresentationService {
    private final StudioEaselQueries studioEaselQueries;

    public record EaselData(
            com.jeeklee.loft.studio.application.dto.ActiveStudioData active,
            java.util.List<com.jeeklee.loft.studio.application.dto.AnnouncementData> items,
            java.time.@org.jspecify.annotations.Nullable Instant nextChangeAt) {}

    private final java.time.Clock clock;

    public EaselData getEasel(String id) {
        var e = studioEaselQueries.get(StudioIds.studio(id));
        return new EaselData(
                com.jeeklee.loft.studio.application.dto.ActiveStudioData.of(e.active()),
                e.announcements().items().stream()
                        .map(a -> com.jeeklee.loft.studio.application.dto.AnnouncementData.of(a, clock))
                        .toList(),
                e.announcements().nextChangeAt());
    }
}
