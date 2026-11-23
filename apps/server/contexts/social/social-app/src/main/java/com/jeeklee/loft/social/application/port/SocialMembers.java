package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface SocialMembers {
    Optional<Member> find(UserId id);

    /** Resolve exactly one selector to an onboarded account ID, without loading profile/avatar data. */
    Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle);

    record Avatar(String skin, String hairStyle, String hairColor, String outfit, String accessory) {}

    record Member(String userId, String nickname, String tag, Avatar avatar) {}
}
