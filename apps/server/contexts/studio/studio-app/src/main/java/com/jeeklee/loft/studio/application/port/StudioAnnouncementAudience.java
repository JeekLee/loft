package com.jeeklee.loft.studio.application.port;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;


/** Room membership from the same published world audience used for playlist reads. */
public interface StudioAnnouncementAudience {
    boolean isInside(MemberId member, StudioId studio);
}
