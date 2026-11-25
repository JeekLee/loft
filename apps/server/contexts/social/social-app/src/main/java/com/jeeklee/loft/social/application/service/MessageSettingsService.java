package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class MessageSettingsService {
    private final MessageSettingsTransactions messageSettingsTransactions;

    public String getForCaller(String user) {
        return get(UserId.of(user)).name();
    }

    public String putForCaller(String user, @Nullable String receive) {
        return put(UserId.of(user), receive).name();
    }

    public ReceiveSetting get(UserId user) {
        return messageSettingsTransactions.get(user);
    }

    public ReceiveSetting put(UserId user, @Nullable String receive) {
        return messageSettingsTransactions.put(user, receive);
    }
}
