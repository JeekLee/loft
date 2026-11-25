package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.repository.MessageSettingRepository;
import com.jeeklee.loft.social.domain.exception.MessageErrorCode;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 쪽지 받기 (EVERYONE when never set). Applies to every later send, existing conversations included (ruling R7). */
@Service
@RequiredArgsConstructor
public class MessageSettingsService {

    @Transactional(readOnly = true)
    public String getForCaller(String user) {
        return get(UserId.of(user)).name();
    }

    @Transactional
    public String putForCaller(String user, @Nullable String receive) {
        return put(UserId.of(user), receive).name();
    }

    private final MessageSettingRepository messageSettingRepository;
    private final MessageDao messageDao;
    private final Clock clock;

    @Transactional(readOnly = true)
    public ReceiveSetting get(UserId user) {
        return messageDao.setting(user);
    }

    @Transactional
    public ReceiveSetting put(UserId user, @Nullable String receive) {
        ReceiveSetting value;
        try {
            value = ReceiveSetting.of(receive);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(MessageErrorCode.INVALID_REQUEST, e);
        }
        messageSettingRepository.save(user, value, clock.instant());
        return value;
    }
}
