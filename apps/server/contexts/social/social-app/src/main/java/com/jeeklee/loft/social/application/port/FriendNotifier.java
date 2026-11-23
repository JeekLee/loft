package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;

/** Invoked only after the mutation commits. Declines notify only the decliner. */
public interface FriendNotifier {
    void changed(Set<UserId> users, Kind kind);

    enum Kind {
        REQUESTED,
        ACCEPTED,
        DECLINED,
        CANCELLED,
        UNFRIENDED,
        BLOCKED,
        DELETED,
        SETTINGS
    }
}
