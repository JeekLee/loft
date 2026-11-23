package com.jeeklee.loft.message.application.repository;

import com.jeeklee.loft.message.domain.model.*;
import java.time.Instant;

public interface MessageSettingRepository {
    void save(UserId user, ReceiveSetting receive, Instant now);
}
