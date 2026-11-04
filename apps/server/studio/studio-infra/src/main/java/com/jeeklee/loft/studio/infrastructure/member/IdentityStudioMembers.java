package com.jeeklee.loft.studio.infrastructure.member;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.Nickname;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.studio.application.port.MemberName;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.domain.model.MemberId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@link StudioMembers} from identity (CONTEXT_MAP {@code studio → identity}): a member's id is the identity
 * {@code UserId} value; the name and tag are the user's current nickname. One primary-key read per distinct member
 * (admin lists are short).
 */
@Component
public class IdentityStudioMembers implements StudioMembers {

    private final UserRepository users;

    public IdentityStudioMembers(UserRepository users) {
        this.users = users;
    }

    @Override
    public Map<MemberId, MemberName> namesOf(Collection<MemberId> members) {
        Map<MemberId, MemberName> names = new LinkedHashMap<>();
        for (MemberId member : new LinkedHashSet<>(members)) {
            users.findById(new UserId(member.value()))
                    .flatMap(user -> user.nickname())
                    .map(IdentityStudioMembers::name)
                    .ifPresent(name -> names.put(member, name));
        }
        return names;
    }

    private static MemberName name(Nickname nickname) {
        return new MemberName(nickname.name().value(), nickname.tag().value());
    }
}
