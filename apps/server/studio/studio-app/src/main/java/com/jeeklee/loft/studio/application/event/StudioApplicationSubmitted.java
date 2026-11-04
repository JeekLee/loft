package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** A user applied for a studio. Published inside the transaction; consume AFTER_COMMIT. */
public record StudioApplicationSubmitted(ApplicationId applicationId, MemberId applicantId, StudioName name) {}
