package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.StudioDesign;

/** Read projection policy; disabling designs never overwrites persisted studio data. */
public record StudioDesigns(boolean enabled) {
    public StudioDesign visible(StudioDesign stored) {
        return enabled ? stored : StudioDesign.DEFAULT;
    }

    public StudioView view(com.jeeklee.loft.studio.domain.model.Studio studio) {
        return StudioView.of(studio).withDesign(visible(studio.design()));
    }
}
