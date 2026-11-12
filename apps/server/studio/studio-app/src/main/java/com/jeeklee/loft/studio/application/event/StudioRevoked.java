package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;

/** An admin took the studio back: its slot is free and its lock cleared. {@code noticeId} is the stored notice for the former owner. Notification storage consumes BEFORE_COMMIT; external side effects consume AFTER_COMMIT. */
public record StudioRevoked(
        StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name, Reason reason, NoticeId noticeId) {}
