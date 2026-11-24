package com.jeeklee.loft.playback.infrastructure.external.studio;

import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.util.Comparator;
import java.util.List;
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
    public List<PublicStudio> publicStudios() {
        return queries.directory().stream()
                .filter(s -> s.kind() == StudioKind.PUBLIC)
                .map(s -> new PublicStudio(s.studioId().value(), s.name().value()))
                .sorted(Comparator.comparing(PublicStudio::name))
                .toList();
    }

    @Override
    public boolean isRegular(String studioId, MemberId member) {
        return regulars.isRegular(
                new StudioId(studioId), new com.jeeklee.loft.studio.domain.model.common.MemberId(member.value()));
    }

    @Override
    public boolean wellFormed(String studioId) {
        try {
            new StudioId(studioId);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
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
