package com.jeeklee.loft.message.application.repository;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.setting.ReceiveSetting;

import java.time.Instant;

public interface MessageSettingRepository {
    void save(UserId user, ReceiveSetting receive, Instant now);
}
