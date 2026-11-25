package com.jeeklee.loft.moderation.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.MemberNickname;
import com.jeeklee.loft.moderation.application.port.Members;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link Members} from identity (CONTEXT_MAP {@code moderation → identity}): existence, current role (KI-005: never
 * the session's snapshot) and nickname, read from {@link UserRepository} on every call.
 */
@Component
@RequiredArgsConstructor
class IdentityMembers implements Members {

    private final UserRepository userRepository;

    @Override
    public Optional<Member> find(MemberId id) {
        return userRepository.findById(new UserId(id.value())).map(IdentityMembers::member);
    }

    @Override
    public Map<MemberId, Member> findAll(Collection<MemberId> ids) {
        Map<MemberId, Member> found = new HashMap<>();
        for (User user : userRepository.findAllById(
                ids.stream().map(id -> new UserId(id.value())).toList())) {
            Member member = member(user);
            found.put(member.id(), member);
        }
        return found;
    }

    private static Member member(User user) {
        return new Member(
                new MemberId(user.id().value()),
                user.nicknameIfSet()
                        .map(n -> new MemberNickname(n.name().value(), n.tag().value()))
                        .orElse(null),
                user.role() == Role.ADMIN);
    }
}
