package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.port.PlaybackMembers;
import com.jeeklee.loft.playback.application.port.PlaybackMembers.Member;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The {@link Actor} of an HTTP call (M5 P5): the signed-in member's nickname now (the adder name snapshot, ruling
 * R17) and admin only when the session's {@code ROLE_ADMIN} and the stored role agree — the same rule the security
 * chain applies to {@code /api/admin/**} (KI-005: a demoted admin loses it at once, a promoted user needs a new
 * login).
 */
@Service
@RequiredArgsConstructor
public class PlaybackActors {

    private final PlaybackMembers playbackMembers;

    /** {@code COM-401} when the account is gone (deleted while the session lived). */
    public Actor actor(MemberId id, boolean sessionAdmin) {
        Member member =
                playbackMembers.find(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED));
        return new Actor(id, member.displayName(), sessionAdmin && member.admin());
    }
}
