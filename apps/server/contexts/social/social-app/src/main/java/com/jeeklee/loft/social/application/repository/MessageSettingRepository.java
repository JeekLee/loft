package com.jeeklee.loft.social.application.repository;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Instant;

public interface MessageSettingRepository {
    void save(UserId user, ReceiveSetting receive, Instant now);
}
