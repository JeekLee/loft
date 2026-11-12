package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** An admin approved an application; {@code studioId} was allocated at {@code location}. {@code noticeId} is the stored notice for the applicant (live push uses the same id). Notification storage consumes BEFORE_COMMIT; external side effects consume AFTER_COMMIT. */
public record StudioApplicationApproved(
        ApplicationId applicationId,
        MemberId applicantId,
        StudioId studioId,
        FloorSlot location,
        StudioName name,
        NoticeId noticeId) {}
