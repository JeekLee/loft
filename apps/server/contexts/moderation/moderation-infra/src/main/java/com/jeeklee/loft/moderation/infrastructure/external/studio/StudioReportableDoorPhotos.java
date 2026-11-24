package com.jeeklee.loft.moderation.infrastructure.external.studio;

import com.jeeklee.loft.moderation.application.port.ReportableDoorPhotos;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** The moderation → studio connector; public and ended studios are never reportable. */
@Component
public class StudioReportableDoorPhotos implements ReportableDoorPhotos {
    private final StudioQueries studios;

    public StudioReportableDoorPhotos(StudioQueries studios) {
        this.studios = studios;
    }

    @Override
    public Optional<Photo> describe(String studioId) {
        return studios.recorded(new StudioId(studioId))
                .filter(studio -> studio.ownerId() != null)
                .map(studio -> new Photo(
                        new MemberId(Objects.requireNonNull(studio.ownerId()).value()),
                        studios.active(new StudioId(studioId))
                                .map(StudioView::doorPhotoVersion)
                                .orElse(0L),
                        studio.name().value(),
                        studio.location().floor().value(),
                        studio.location().slot().value()));
    }

    private static Photo photoOf(StudioView studio) {
        var owner = Objects.requireNonNull(studio.ownerId());
        return new Photo(
                new MemberId(owner.value()),
                studio.doorPhotoVersion(),
                studio.name().value(),
                studio.location().floor().value(),
                studio.location().slot().value());
    }

    @Override
    public Optional<Photo> find(String studioId) {
        return studios.active(new StudioId(studioId))
                .filter(studio -> studio.ownerId() != null)
                .map(StudioReportableDoorPhotos::photoOf);
    }
}
