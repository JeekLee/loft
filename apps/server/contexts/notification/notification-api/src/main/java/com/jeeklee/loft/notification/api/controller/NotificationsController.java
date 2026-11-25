package com.jeeklee.loft.notification.api.controller;

import com.jeeklee.loft.notification.api.api.NotificationsApi;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.application.service.NotificationService;
import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NotificationsController implements NotificationsApi {
    private final NotificationService notificationService;

    private UUID me(String callerId) {
        return UUID.fromString(callerId);
    }

    @Override
    public NotificationResponses.Page list(
            @CurrentUserId String callerId, @Nullable String before, @Nullable String limit, @Nullable String filter) {
        return NotificationResponses.Page.of(notificationService.list(me(callerId), filter, before, limit));
    }

    @Override
    public NotificationResponses.ReadResult read(@CurrentUserId String callerId, ReadRequest body) {
        return new NotificationResponses.ReadResult(
                notificationService.markRead(me(callerId), body.ids()).unreadCount());
    }
}
