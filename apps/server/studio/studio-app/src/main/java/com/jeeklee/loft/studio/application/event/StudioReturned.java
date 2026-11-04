package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** The owner gave the studio back: its slot is free and its lock cleared. Consume AFTER_COMMIT. */
public record StudioReturned(StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name) {}
