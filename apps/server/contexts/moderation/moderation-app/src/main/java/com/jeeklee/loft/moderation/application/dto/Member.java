package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.util.Optional;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A user as moderation needs them: whether they may moderate, and the nickname to show (none before onboarding).
 * Read fresh from identity on every use (KI-005: the session's role is a login-time snapshot).
 */
public record Member(@NonNull MemberId id, @Nullable MemberNickname nickname, boolean admin) {

    public Optional<MemberNickname> nicknameIfSet() {
        return Optional.ofNullable(nickname);
    }
}
