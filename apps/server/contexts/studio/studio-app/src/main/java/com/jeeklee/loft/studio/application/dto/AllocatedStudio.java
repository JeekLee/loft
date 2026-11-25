package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import lombok.NonNull;

/** The result of an approval: the new studio and where it sits. */
public record AllocatedStudio(
        @NonNull StudioId studioId, @NonNull FloorSlot location) {}
