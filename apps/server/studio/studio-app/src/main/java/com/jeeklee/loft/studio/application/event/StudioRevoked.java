package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** A studio decision; notification storage consumes BEFORE_COMMIT, external side effects AFTER_COMMIT. */
public record StudioRevoked(StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name, Reason reason) {}
