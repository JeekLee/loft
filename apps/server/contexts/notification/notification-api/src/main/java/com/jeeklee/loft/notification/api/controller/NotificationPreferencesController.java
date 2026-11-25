package com.jeeklee.loft.notification.api.controller;

import com.jeeklee.loft.notification.api.api.NotificationPreferencesApi;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.application.service.NotificationPreferences;
import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NotificationPreferencesController implements NotificationPreferencesApi {
    private final NotificationPreferences notificationPreferences;

    @Override
    public NotificationResponses.Preferences get(@CurrentUserId String callerId) {
        return new NotificationResponses.Preferences(
                notificationPreferences.getForCaller(callerId).friendPerform());
    }

    @Override
    public NotificationResponses.Preferences update(@CurrentUserId String callerId, UpdateRequest body) {
        return new NotificationResponses.Preferences(notificationPreferences
                .updateForCaller(callerId, body.friendPerform())
                .friendPerform());
    }
}
