package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** After-commit invalidation hints through the existing per-socket outbound queues, including unjoined tabs. */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
public class WorldFriendNotifier implements FriendNotifier {
    private static final ServerMessage CHANGED = ServerMessage.newBuilder()
            .setFriendsChanged(FriendsChanged.getDefaultInstance())
            .build();
    private final WorldRealtime worldRealtime;

    @Override
    public void changed(Set<UserId> users, Kind kind) {
        for (UserId user : users) {
            try {
                worldRealtime.outbound().toUser(new ParticipantId(user.value().toString()), CHANGED);
            } catch (RuntimeException e) {
                log.warn("Friends change hint could not be queued ({})", kind);
            }
        }
    }
}
