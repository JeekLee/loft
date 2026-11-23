package com.jeeklee.loft.identity.application.dao;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.Optional;

/** ID-only lookups for privacy decisions, without loading a target's profile or resolving its avatar. */
public interface UserLookupDao {
    Optional<UserId> onboardedId(UserId id);

    Optional<UserId> exactOnboardedId(String name, String tag);
}
