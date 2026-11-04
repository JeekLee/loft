package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.StudioId;

/** The result of an approval: the new studio and where it sits. */
public record AllocatedStudio(StudioId studioId, FloorSlot location) {}
