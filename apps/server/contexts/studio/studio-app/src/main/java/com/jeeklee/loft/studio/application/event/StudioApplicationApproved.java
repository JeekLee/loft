package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** A studio decision; notification storage consumes BEFORE_COMMIT, external side effects AFTER_COMMIT. */
public record StudioApplicationApproved(
        ApplicationId applicationId, MemberId applicantId, StudioId studioId, FloorSlot location, StudioName name) {}
