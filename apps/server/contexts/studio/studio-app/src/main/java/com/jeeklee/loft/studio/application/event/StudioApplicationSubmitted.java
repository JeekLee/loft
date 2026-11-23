package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioName;

/** A user applied for a studio. Published inside the transaction; consume AFTER_COMMIT. */
public record StudioApplicationSubmitted(ApplicationId applicationId, MemberId applicantId, StudioName name) {}
