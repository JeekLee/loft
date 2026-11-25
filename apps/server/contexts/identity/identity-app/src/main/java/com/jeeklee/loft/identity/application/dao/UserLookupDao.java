package com.jeeklee.loft.identity.application.dao;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.Optional;

/** ID-only lookups for privacy decisions, without loading a target's profile or resolving its avatar. */
public interface UserLookupDao {
    default Optional<String> onboardedUserId(String id) {
        return onboardedId(new UserId(id)).map(UserId::value);
    }

    default Optional<String> exactOnboardedUserId(String name, String tag) {
        return exactOnboardedId(name, tag).map(UserId::value);
    }

    Optional<UserId> onboardedId(UserId id);

    Optional<UserId> exactOnboardedId(String name, String tag);
}
