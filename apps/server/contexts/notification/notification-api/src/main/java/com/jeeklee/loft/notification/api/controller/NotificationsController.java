package com.jeeklee.loft.notification.api.controller;

import com.jeeklee.loft.notification.api.api.NotificationsApi;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.application.service.NotificationService;
import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NotificationsController implements NotificationsApi {
    private final NotificationService notificationService;

    @Override
    public NotificationResponses.Page list(
            @CurrentUserId String callerId, @Nullable String before, @Nullable String limit, @Nullable String filter) {
        return NotificationResponses.Page.of(notificationService.listForCaller(callerId, filter, before, limit));
    }

    @Override
    public NotificationResponses.ReadResult read(@CurrentUserId String callerId, ReadRequest body) {
        return new NotificationResponses.ReadResult(
                notificationService.markReadForCaller(callerId, body.ids()).unreadCount());
    }
}
