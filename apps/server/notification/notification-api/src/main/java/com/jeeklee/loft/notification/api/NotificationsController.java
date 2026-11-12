package com.jeeklee.loft.notification.api;

import com.jeeklee.loft.notification.application.service.NotificationService;
import com.jeeklee.loft.notification.domain.exception.NotificationErrorCode;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@NotificationFeature
public class NotificationsController implements NotificationsApi {
    private final NotificationService notifications;
    private final HttpServletRequest request;

    public NotificationsController(NotificationService notifications, HttpServletRequest request) {
        this.notifications = notifications;
        this.request = request;
    }

    private UUID me() {
        var p = request.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return UUID.fromString(p.getName());
    }

    @Override
    public NotificationResponses.Page list(@Nullable String before, @Nullable String limit) {
        UUID user = me();
        int size = 20;
        if (limit != null) {
            try {
                size = Integer.parseInt(limit);
            } catch (NumberFormatException e) {
                throw ExceptionCreator.create(NotificationErrorCode.INVALID_PAGING);
            }
        }
        return NotificationResponses.Page.of(notifications.page(user, before, size));
    }

    @Override
    public NotificationResponses.ReadResult read(ReadRequest body) {
        return new NotificationResponses.ReadResult(
                notifications.markRead(me(), body.ids()).unreadCount());
    }
}
