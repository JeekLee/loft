package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** A studio decision; its durable fact is recorded in this transaction and notification consumes after commit. */
public record StudioApplicationApproved(
        ApplicationId applicationId, MemberId applicantId, StudioId studioId, FloorSlot location, StudioName name) {
    public String studioIdValue() {
        return studioId.value();
    }

    public String applicantIdValue() {
        return applicantId.value();
    }

    public String nameValue() {
        return name.value();
    }

    public String applicationIdValue() {
        return applicationId.value();
    }

    public int floorValue() {
        return location.floor().value();
    }

    public int slotValue() {
        return location.slot().value();
    }
}
