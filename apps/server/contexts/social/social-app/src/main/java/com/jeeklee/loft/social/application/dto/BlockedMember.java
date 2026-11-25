package com.jeeklee.loft.social.application.dto;

import com.jeeklee.loft.social.application.port.SocialMembers.Nickname;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** One row of a block list: who, their nickname now (null for a deleted account), since when. */
public record BlockedMember(
        @NonNull UserId id,
        @Nullable Nickname nickname,
        @NonNull Instant blockedAt) {}
