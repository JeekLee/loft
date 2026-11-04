package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** A new studio exists at {@code location}, open (not locked). Consume AFTER_COMMIT. */
public record StudioAllocated(StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name) {}
