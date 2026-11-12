package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;

/** A legacy result transitioned to acknowledged inside the studio transaction. */
public record StudioNoticeAcknowledged(MemberId recipient, NoticeId noticeId) {}
