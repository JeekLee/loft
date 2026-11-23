package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;

public interface SocialBlocks {
    boolean eitherWay(UserId a, UserId b);
}
