package com.jeeklee.loft.social.infrastructure.external.realtime;

import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.social.application.dto.MessagesChange;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.application.port.MessagePusher;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Preserve the existing after-commit callers and synchronous enqueue timing. */
@Primary
@Component
@RequiredArgsConstructor
public class SocialChangePushes implements FriendNotifier, MessagePusher {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Friends(Set<String> users, String kind) {}

    public record Message(String user, MessagesChange change) {}

    @Override
    public void changed(Set<UserId> users, Kind kind) {
        inProcessIntegrationEvents.publish(
                "social.friends-changed",
                new Friends(users.stream().map(Object::toString).collect(Collectors.toUnmodifiableSet()), kind.name()));
    }

    @Override
    public void changed(UserId user, MessagesChange change) {
        inProcessIntegrationEvents.publish("social.messages-changed", new Message(user.toString(), change));
    }
}
