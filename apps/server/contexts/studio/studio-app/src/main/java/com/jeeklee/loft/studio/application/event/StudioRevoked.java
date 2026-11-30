package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** A studio decision; its durable fact is recorded in this transaction and notification consumes after commit. */
public record StudioRevoked(StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name, Reason reason) {
    public String studioIdValue() {
        return studioId.value();
    }

    public String ownerIdValue() {
        return ownerId.value();
    }

    public String nameValue() {
        return name.value();
    }

    public int floorValue() {
        return location.floor().value();
    }

    public int slotValue() {
        return location.slot().value();
    }

    public String reasonValue() {
        return reason.value();
    }
}
