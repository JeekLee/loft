package com.jeeklee.loft.studio.application.port;

import com.jeeklee.loft.studio.domain.model.*;

/** Room membership from the same published world audience used for playlist reads. */
public interface StudioAnnouncementAudience {
    boolean isInside(MemberId member, StudioId studio);
}
