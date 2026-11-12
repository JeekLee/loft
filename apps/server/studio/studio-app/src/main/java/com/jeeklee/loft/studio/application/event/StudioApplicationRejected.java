package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** An admin rejected an application with a reason. {@code noticeId} is the stored notice for the applicant. Notification storage consumes BEFORE_COMMIT; external side effects consume AFTER_COMMIT. */
public record StudioApplicationRejected(
        ApplicationId applicationId, MemberId applicantId, StudioName name, Reason reason, NoticeId noticeId) {}
