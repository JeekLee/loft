package com.jeeklee.loft.social.api.realtime;

import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.social.application.port.SocialPushDelivery;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** After-commit invalidation hints through the existing per-socket outbound queues, including unjoined tabs. */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocialFriendPushes {
    private static final ServerMessage CHANGED = ServerMessage.newBuilder()
            .setFriendsChanged(FriendsChanged.getDefaultInstance())
            .build();
    private final SocialPushDelivery socialPushDelivery;

    public record Friends(Set<String> users, String kind) {}

    @IntegrationEventListener(value = "social.friends-changed", consumer = "social.friends-push")
    public void consume(Friends event, DeliveryContext context) {
        changed(event.users(), event.kind());
    }

    public void changed(Set<String> users, String kind) {
        for (String user : users) {
            try {
                socialPushDelivery.toUser(user, CHANGED.toByteArray());
            } catch (RuntimeException e) {
                log.warn("Friends change hint could not be queued ({})", kind);
            }
        }
    }
}
