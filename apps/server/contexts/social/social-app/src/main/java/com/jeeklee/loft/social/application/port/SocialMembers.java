package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface SocialMembers {
    Optional<Member> find(UserId id);

    /** Nickname of an onboarded account only; does not load or resolve avatar data. */
    Optional<Nickname> onboardedNickname(UserId id);

    /** Malformed handle syntax; each use case chooses its own public error code. */
    final class InvalidHandle extends RuntimeException {}

    /** Any existing account, including accounts that have not onboarded. */
    Optional<UserId> account(UserId id);

    /** Current nicknames; accounts without a nickname or deleted accounts are absent. */
    java.util.Map<UserId, Nickname> nicknames(java.util.Collection<UserId> ids);

    record Nickname(String name, String tag) {}

    /**
     * Resolve an onboarded account without loading profile/avatar data. An ID takes precedence over a handle;
     * handles use identity's exact normalised match, never a prefix or partial match.
     *
     * @throws InvalidHandle for malformed handle syntax
     */
    Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle);

    record Avatar(String skin, String hairStyle, String hairColor, String outfit, String accessory) {}

    record Member(String userId, String nickname, String tag, Avatar avatar) {}
}
