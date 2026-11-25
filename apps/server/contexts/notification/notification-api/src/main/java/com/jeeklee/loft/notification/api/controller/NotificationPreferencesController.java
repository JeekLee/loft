package com.jeeklee.loft.notification.api.controller;

import com.jeeklee.loft.notification.api.api.NotificationPreferencesApi;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.application.service.NotificationPreferences;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NotificationPreferencesController implements NotificationPreferencesApi {
    private final NotificationPreferences preferences;
    private final HttpServletRequest request;

    private UUID me() {
        var p = request.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UUID.fromString(p.getName());
    }

    @Override
    public NotificationResponses.Preferences get() {
        return new NotificationResponses.Preferences(preferences.get(me()).friendPerform());
    }

    @Override
    public NotificationResponses.Preferences update(UpdateRequest body) {
        return new NotificationResponses.Preferences(
                preferences.update(me(), body.friendPerform()).friendPerform());
    }
}
