package com.jeeklee.loft.studio.infrastructure.external.identity;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.studio.application.port.MemberName;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@link StudioMembers} from identity (CONTEXT_MAP {@code studio → identity}): a member's id is the identity
 * {@code UserId} value; the name and tag are the user's current nickname. One batched read for the whole list
 * ({@link UserRepository#findAllById}), so an admin page costs one query however many studios there are.
 */
@Component
public class IdentityStudioMembers implements StudioMembers {

    private final UserRepository users;

    public IdentityStudioMembers(UserRepository users) {
        this.users = users;
    }

    @Override
    public java.util.Optional<MemberId> findExactNickname(String name, String tag) {
        return users.findExactNickname(name, tag)
                .map(user -> new MemberId(user.id().value()));
    }

    @Override
    public boolean isAdmin(MemberId member) {
        return users.findById(new UserId(member.value()))
                .map(user -> user.role() == com.jeeklee.loft.identity.domain.model.user.Role.ADMIN)
                .orElse(false);
    }

    @Override
    public boolean onboarded(MemberId member) {
        return users.findById(new UserId(member.value()))
                .filter(User::onboarded)
                .isPresent();
    }

    @Override
    public boolean exists(MemberId member) {
        return users.findById(new UserId(member.value())).isPresent();
    }

    @Override
    public Map<MemberId, MemberName> namesOf(Collection<MemberId> members) {
        if (members.isEmpty()) {
            return Map.of();
        }
        List<UserId> ids = new LinkedHashSet<>(members)
                .stream().map(member -> new UserId(member.value())).toList();
        Map<MemberId, MemberName> names = new HashMap<>();
        for (User user : users.findAllById(ids)) {
            user.nickname()
                    .ifPresent(nickname -> names.put(new MemberId(user.id().value()), name(nickname)));
        }
        return names;
    }

    private static MemberName name(Nickname nickname) {
        return new MemberName(nickname.name().value(), nickname.tag().value());
    }
}
