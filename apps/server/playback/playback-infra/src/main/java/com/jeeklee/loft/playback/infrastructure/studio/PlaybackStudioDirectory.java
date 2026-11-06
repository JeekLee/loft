package com.jeeklee.loft.playback.infrastructure.studio;

import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.StudioKindView;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioKind;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** {@link StudioDirectoryView} over studio-app's {@link StudioQueries} (CONTEXT_MAP: playback → studio). */
@Component
class PlaybackStudioDirectory implements StudioDirectoryView {

    private final StudioQueries queries;
    private final StudioRegularsService regulars;

    PlaybackStudioDirectory(StudioQueries queries, StudioRegularsService regulars) {
        this.queries = queries;
        this.regulars = regulars;
    }

    @Override
    public boolean isRegular(String studioId, MemberId member) {
        return regulars.isRegular(
                new StudioId(studioId), new com.jeeklee.loft.studio.domain.model.MemberId(member.value()));
    }

    @Override
    public Optional<StudioRef> studio(String studioId) {
        StudioId id;
        try {
            id = new StudioId(studioId);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return queries.active(id)
                .map(view -> new StudioRef(
                        view.kind() == StudioKind.PUBLIC ? StudioKindView.PUBLIC : StudioKindView.ALLOCATED,
                        view.ownerId() == null
                                ? null
                                : new MemberId(view.ownerId().value())));
    }
}
