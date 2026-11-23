package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.repository.MessageSettingRepository;
import com.jeeklee.loft.social.domain.exception.MessageErrorCode;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Clock;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 쪽지 받기 (EVERYONE when never set). Applies to every later send, existing conversations included (ruling R7). */
@Service
public class MessageSettingsService {
    private final MessageSettingRepository settings;
    private final MessageDao dao;
    private final Clock clock;

    public MessageSettingsService(MessageSettingRepository settings, MessageDao dao, Clock clock) {
        this.settings = settings;
        this.dao = dao;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReceiveSetting get(UserId user) {
        return dao.setting(user);
    }

    @Transactional
    public ReceiveSetting put(UserId user, @Nullable String receive) {
        ReceiveSetting value = Arrays.stream(ReceiveSetting.values())
                .filter(s -> s.name().equals(receive))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(MessageErrorCode.INVALID_REQUEST));
        settings.save(user, value, clock.instant());
        return value;
    }
}
