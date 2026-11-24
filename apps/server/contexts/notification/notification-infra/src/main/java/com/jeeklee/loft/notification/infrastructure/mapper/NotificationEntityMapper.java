package com.jeeklee.loft.notification.infrastructure.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import com.jeeklee.loft.notification.infrastructure.entity.NotificationJpaEntity;
import org.springframework.stereotype.Component;

@Component
public class NotificationEntityMapper {
    private final ObjectMapper json;

    public NotificationEntityMapper(ObjectMapper json) {
        this.json = json;
    }

    public String payload(NotificationPayload payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid notification payload", e);
        }
    }

    public Notification domain(NotificationJpaEntity row) {
        try {
            Class<? extends NotificationPayload> type = switch (row.kind()) {
                case STUDIO_APPROVED, STUDIO_REJECTED, STUDIO_REVOKED -> NotificationPayload.Studio.class;
                case FRIEND_REQUEST_RECEIVED -> NotificationPayload.FriendRequest.class;
                case FRIEND_REQUEST_ACCEPTED -> NotificationPayload.FriendAccepted.class;
                case FRIEND_PERFORM_STARTED -> NotificationPayload.Perform.class;
                case MESSAGE_RECEIVED -> NotificationPayload.Message.class;
            };
            return new Notification(
                    new NotificationId(row.id()),
                    new UserId(row.recipient()),
                    row.kind(),
                    row.actor() == null ? null : new UserId(row.actor()),
                    json.readValue(row.payload(), type),
                    row.dedupeKey(),
                    row.createdAt(),
                    row.readAt());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored notification", e);
        }
    }
}
