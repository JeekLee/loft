package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Optional;

public interface FriendStudios {
    Optional<Studio> allocated(UserId owner);

    Optional<Studio> find(String id);

    record Studio(String id, String name, int floorNumber, boolean locked) {}
}
