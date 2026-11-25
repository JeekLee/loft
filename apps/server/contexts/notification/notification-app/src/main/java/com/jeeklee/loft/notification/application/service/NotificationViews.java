package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.dto.NotificationItem;
import com.jeeklee.loft.notification.application.port.NotificationMembers;
import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import java.util.*;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationViews {
    private final NotificationMembers notificationMembers;

    public List<NotificationItem> items(List<Notification> items) {
        Set<UUID> ids = items.stream()
                .map(Notification::actor)
                .filter(Objects::nonNull)
                .map(UserId::value)
                .collect(Collectors.toSet());
        var names = ids.isEmpty() ? Map.<UUID, NotificationMembers.Member>of() : notificationMembers.findAll(ids);
        return items.stream()
                .map(n -> {
                    var actorId = n.actor();
                    UUID actor = actorId == null ? null : actorId.value();
                    var member = actor == null ? null : names.get(actor);
                    NotificationItem.Actor a = actor == null
                            ? null
                            : new NotificationItem.Actor(
                                    actor,
                                    member == null ? null : member.displayName(),
                                    member == null ? null : member.tag());
                    var s = n.payload() instanceof NotificationPayload.Studio p
                            ? new NotificationItem.Studio(p.studioName(), p.floor(), p.slot(), p.reason())
                            : null;
                    var f = n.payload() instanceof NotificationPayload.FriendRequest p
                            ? new NotificationItem.FriendRequest(p.state().name())
                            : null;
                    var perform = n.payload() instanceof NotificationPayload.Perform p
                            ? new NotificationItem.Perform(p.studioId(), p.floor(), p.slot(), p.live())
                            : null;
                    var message = n.payload() instanceof NotificationPayload.Message p
                            ? new NotificationItem.Message(p.conversationId(), p.count(), p.preview())
                            : null;
                    return new NotificationItem(
                            n.id().value(),
                            n.kind().name(),
                            n.createdAt(),
                            n.readAt() != null,
                            a,
                            s,
                            f,
                            perform,
                            message);
                })
                .toList();
    }
}
