package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** Door state committed in the same transaction; world consumes AFTER_COMMIT. */
public record StudioDoorChanged(StudioId studioId, StudioView studio) {}
