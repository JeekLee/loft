package com.jeeklee.loft.playback.infrastructure.external.studio;

import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.studio.application.service.StudioQueryPresentationService;
import com.jeeklee.loft.studio.application.service.StudioRegularsPresentationService;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** {@link StudioDirectoryView} over studio-app's {@link StudioQueryPresentationService} (CONTEXT_MAP: playback → studio). */
@Component
@RequiredArgsConstructor
class PlaybackStudioDirectory implements StudioDirectoryView {

    private final StudioQueryPresentationService studioQueryPresentationService;
    private final StudioRegularsPresentationService studioRegularsPresentationService;

    @Override
    public List<PublicStudio> publicStudios() {
        return studioQueryPresentationService.directoryData().stream()
                .filter(s -> "PUBLIC".equals(s.kind()))
                .map(s -> new PublicStudio(s.studioId(), s.name()))
                .sorted(Comparator.comparing(PublicStudio::name))
                .toList();
    }

    @Override
    public boolean isRegular(String studioId, MemberId member) {
        return studioRegularsPresentationService.isRegularMember(studioId, member.value());
    }

    @Override
    public boolean wellFormed(String studioId) {
        return StudioQueryPresentationService.wellFormed(studioId);
    }

    @Override
    public Optional<StudioRef> studio(String studioId) {
        if (!StudioQueryPresentationService.wellFormed(studioId)) return Optional.empty();
        return studioQueryPresentationService
                .activeData(studioId)
                .map(view -> new StudioRef(
                        "PUBLIC".equals(view.kind()) ? StudioKindView.PUBLIC : StudioKindView.ALLOCATED,
                        view.ownerId() == null ? null : new MemberId(view.ownerId())));
    }
}
