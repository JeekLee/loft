package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.social.api.realtime.SocialFriendPushes;
import com.jeeklee.loft.social.api.realtime.SocialMessagePushes;
import com.jeeklee.loft.social.application.dto.MessagesChange;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Independent consumer records; realtime mappers retain only the unchanged wire encoding and enqueue path. */
@Component
@RequiredArgsConstructor
public class SocialPushEvents {
    private final SocialFriendPushes socialFriendPushes;
    private final SocialMessagePushes socialMessagePushes;

    public record Friends(Set<String> users, String kind) {}

    public record Message(String user, MessagesChange change) {}

    @IntegrationEventListener(value = "social.friends-changed", consumer = "social.friends-push")
    public void friends(Friends event, DeliveryContext context) {
        socialFriendPushes.changed(event.users(), event.kind());
    }

    @IntegrationEventListener(value = "social.messages-changed", consumer = "social.messages-push")
    public void message(Message event, DeliveryContext context) {
        socialMessagePushes.changed(event.user(), event.change());
    }
}
