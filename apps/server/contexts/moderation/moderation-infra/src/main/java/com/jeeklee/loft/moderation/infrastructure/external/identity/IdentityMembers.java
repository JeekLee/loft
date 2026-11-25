package com.jeeklee.loft.moderation.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.UserQueries;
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
 * the session's snapshot) and nickname, read from {@link UserQueries} on every call.
 */
@Component
@RequiredArgsConstructor
class IdentityMembers implements Members {

    private final UserQueries userQueries;

    @Override
    public Optional<Member> find(MemberId id) {
        return userQueries.findById(id.value()).map(IdentityMembers::member);
    }

    @Override
    public Map<MemberId, Member> findAll(Collection<MemberId> ids) {
        Map<MemberId, Member> found = new HashMap<>();
        for (UserData user :
                userQueries.findAllById(ids.stream().map(id -> id.value()).toList())) {
            Member member = member(user);
            found.put(member.id(), member);
        }
        return found;
    }

    private static Member member(UserData user) {
        return new Member(
                new MemberId(user.id()),
                user.nicknameIfSet()
                        .map(n -> new MemberNickname(n.name(), n.tag()))
                        .orElse(null),
                "ADMIN".equals(user.role()));
    }
}
