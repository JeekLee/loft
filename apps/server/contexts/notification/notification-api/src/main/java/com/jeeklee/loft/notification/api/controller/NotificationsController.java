package com.jeeklee.loft.notification.api.controller;

import com.jeeklee.loft.notification.api.api.NotificationsApi;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.application.service.NotificationService;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class NotificationsController implements NotificationsApi {
    private final NotificationService notificationService;
    private final HttpServletRequest httpServletRequest;

    private UUID me() {
        var p = httpServletRequest.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UUID.fromString(p.getName());
    }

    @Override
    public NotificationResponses.Page list(@Nullable String before, @Nullable String limit, @Nullable String filter) {
        return NotificationResponses.Page.of(notificationService.list(me(), filter, before, limit));
    }

    @Override
    public NotificationResponses.ReadResult read(ReadRequest body) {
        return new NotificationResponses.ReadResult(
                notificationService.markRead(me(), body.ids()).unreadCount());
    }
}
