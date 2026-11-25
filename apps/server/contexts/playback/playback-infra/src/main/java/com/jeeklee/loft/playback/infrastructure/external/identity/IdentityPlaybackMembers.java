package com.jeeklee.loft.playback.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.service.UserQueries;
import com.jeeklee.loft.playback.application.port.PlaybackMembers;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link PlaybackMembers} from identity (CONTEXT_MAP {@code playback → identity}, M5 P5): the nickname's name (without
 * the {@code #tag}: design spec §7 shows the tag on hover only) and the stored role, read from {@link UserQueries}
 * on every call (KI-005).
 */
@Component
@RequiredArgsConstructor
class IdentityPlaybackMembers implements PlaybackMembers {

    private final UserQueries userQueries;

    @Override
    public Optional<Member> find(MemberId id) {
        return userQueries
                .findById(id.value())
                .flatMap(user ->
                        user.nicknameIfSet().map(nickname -> new Member(nickname.name(), "ADMIN".equals(user.role()))));
    }
}
