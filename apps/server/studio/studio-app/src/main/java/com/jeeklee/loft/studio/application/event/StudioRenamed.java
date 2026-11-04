package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** The owner renamed a studio (only when the name changed). Consume AFTER_COMMIT. */
public record StudioRenamed(StudioId studioId, FloorSlot location, StudioName previousName, StudioName name) {}
