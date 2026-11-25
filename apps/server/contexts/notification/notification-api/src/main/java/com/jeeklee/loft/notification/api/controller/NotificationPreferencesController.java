package com.jeeklee.loft.notification.api.controller;

import com.jeeklee.loft.notification.api.api.NotificationPreferencesApi;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.application.service.NotificationPreferences;
import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NotificationPreferencesController implements NotificationPreferencesApi {
    private final NotificationPreferences notificationPreferences;

    private UUID me(String callerId) {
        return UUID.fromString(callerId);
    }

    @Override
    public NotificationResponses.Preferences get(@CurrentUserId String callerId) {
        return new NotificationResponses.Preferences(
                notificationPreferences.get(me(callerId)).friendPerform());
    }

    @Override
    public NotificationResponses.Preferences update(@CurrentUserId String callerId, UpdateRequest body) {
        return new NotificationResponses.Preferences(notificationPreferences
                .update(me(callerId), body.friendPerform())
                .friendPerform());
    }
}
