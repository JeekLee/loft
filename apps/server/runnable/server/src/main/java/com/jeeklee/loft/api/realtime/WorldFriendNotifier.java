package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.domain.model.UserId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** After-commit invalidation hints through the existing per-socket outbound queues, including unjoined tabs. */
@Slf4j
@Primary
@Component
public class WorldFriendNotifier implements FriendNotifier {
    private static final ServerMessage CHANGED = ServerMessage.newBuilder()
            .setFriendsChanged(FriendsChanged.getDefaultInstance())
            .build();
    private final WorldRuntime world;
    private final boolean enabled;

    public WorldFriendNotifier(WorldRuntime world, FeatureProperties features) {
        this.world = world;
        this.enabled = features.friends();
    }

    @Override
    public void changed(Set<UserId> users, Kind kind) {
        if (!enabled) return;
        for (UserId user : users) {
            try {
                world.outbound().toUser(new ParticipantId(user.value().toString()), CHANGED);
            } catch (RuntimeException e) {
                log.warn("Friends change hint could not be queued ({})", kind);
            }
        }
    }
}
