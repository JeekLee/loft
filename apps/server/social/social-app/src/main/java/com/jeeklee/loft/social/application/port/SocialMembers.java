package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.UserId;
import java.util.Optional;

public interface SocialMembers {
    Optional<Member> find(UserId id);

    Optional<Member> exact(String handle);

    record Avatar(String skin, String hairStyle, String hairColor, String outfit, String accessory) {}

    record Member(String userId, String nickname, String tag, Avatar avatar) {}
}
