package com.jeeklee.loft.moderation.infrastructure.external.studio;

import com.jeeklee.loft.moderation.application.port.ReportableDoorPhotos;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.studio.application.dto.StudioData;
import com.jeeklee.loft.studio.application.service.StudioQueryPresentationService;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The moderation → studio connector; public and ended studios are never reportable. */
@Component
@RequiredArgsConstructor
public class StudioReportableDoorPhotos implements ReportableDoorPhotos {
    private final StudioQueryPresentationService studioQueryPresentationService;

    @Override
    public Optional<Photo> describe(String studioId) {
        return studioQueryPresentationService
                .recordedData(studioId)
                .filter(studio -> studio.ownerId() != null)
                .map(studio -> new Photo(
                        new MemberId(Objects.requireNonNull(studio.ownerId())),
                        studioQueryPresentationService
                                .activeData(studioId)
                                .map(StudioData::doorPhotoVersion)
                                .orElse(0L),
                        studio.name(),
                        studio.floor(),
                        studio.slot()));
    }

    private static Photo photoOf(StudioData studio) {
        var owner = Objects.requireNonNull(studio.ownerId());
        return new Photo(new MemberId(owner), studio.doorPhotoVersion(), studio.name(), studio.floor(), studio.slot());
    }

    @Override
    public Optional<Photo> find(String studioId) {
        return studioQueryPresentationService
                .activeData(studioId)
                .filter(studio -> studio.ownerId() != null)
                .map(StudioReportableDoorPhotos::photoOf);
    }
}
