package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioName;

/** A studio decision; its durable fact is recorded in this transaction and notification consumes after commit. */
public record StudioApplicationRejected(
        ApplicationId applicationId, MemberId applicantId, StudioName name, Reason reason) {
    public String applicantIdValue() {
        return applicantId.value();
    }

    public String nameValue() {
        return name.value();
    }

    public String applicationIdValue() {
        return applicationId.value();
    }

    public String reasonValue() {
        return reason.value();
    }
}
