package com.jeeklee.loft.playback.infrastructure.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.Role;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.playback.application.port.PlaybackMembers;
import com.jeeklee.loft.playback.domain.model.MemberId;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link PlaybackMembers} from identity (CONTEXT_MAP {@code playback → identity}, M5 P5): the nickname as
 * {@code name#tag} and the stored role, read from {@link UserRepository} on every call (KI-005).
 */
@Component
class IdentityPlaybackMembers implements PlaybackMembers {

    private final UserRepository users;

    IdentityPlaybackMembers(UserRepository users) {
        this.users = users;
    }

    @Override
    public Optional<Member> find(MemberId id) {
        return users.findById(new UserId(id.value()))
                .flatMap(user -> user.nickname()
                        .map(nickname -> new Member(
                                nickname.name().value() + "#" + nickname.tag().value(), user.role() == Role.ADMIN)));
    }
}
