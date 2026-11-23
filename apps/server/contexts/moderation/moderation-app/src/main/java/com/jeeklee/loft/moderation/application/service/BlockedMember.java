package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.port.MemberNickname;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One row of a block list: who, their nickname now (null for a deleted account), since when. */
public record BlockedMember(MemberId id, @Nullable MemberNickname nickname, Instant blockedAt) {}
