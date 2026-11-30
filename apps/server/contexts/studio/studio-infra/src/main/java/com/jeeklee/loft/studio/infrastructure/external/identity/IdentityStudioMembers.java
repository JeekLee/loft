package com.jeeklee.loft.studio.infrastructure.external.identity;

import com.jeeklee.loft.identity.api.internal.MemberDirectory;
import com.jeeklee.loft.identity.api.internal.MemberDirectory.MemberData;
import com.jeeklee.loft.identity.api.internal.MemberDirectory.MemberNickname;
import com.jeeklee.loft.studio.application.dto.MemberName;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link StudioMembers} from identity (CONTEXT_MAP {@code studio → identity}): a member's id is the identity
 * {@code UserId} value; the name and tag are the user's current nickname. One batched read for the whole list
 * ({@link MemberDirectory#findAllById}), so an admin page costs one query however many studios there are.
 */
@Component
@RequiredArgsConstructor
public class IdentityStudioMembers implements StudioMembers {

    private final MemberDirectory memberDirectory;

    @Override
    public java.util.Optional<MemberId> findExactNickname(String name, String tag) {
        return memberDirectory.findExactNickname(name, tag).map(user -> new MemberId(user.id()));
    }

    @Override
    public boolean isAdmin(MemberId member) {
        return memberDirectory
                .findById(member.value())
                .map(user -> "ADMIN".equals(user.role()))
                .orElse(false);
    }

    @Override
    public boolean onboarded(MemberId member) {
        return memberDirectory
                .findById(member.value())
                .filter(MemberData::onboarded)
                .isPresent();
    }

    @Override
    public boolean exists(MemberId member) {
        return memberDirectory.findById(member.value()).isPresent();
    }

    @Override
    public Map<MemberId, MemberName> namesOf(Collection<MemberId> members) {
        if (members.isEmpty()) {
            return Map.of();
        }
        List<String> ids = new LinkedHashSet<>(members)
                .stream().map(member -> member.value()).toList();
        Map<MemberId, MemberName> names = new HashMap<>();
        for (MemberData user : memberDirectory.findAllById(ids)) {
            user.nicknameIfSet().ifPresent(nickname -> names.put(new MemberId(user.id()), name(nickname)));
        }
        return names;
    }

    private static MemberName name(MemberNickname nickname) {
        return new MemberName(nickname.name(), nickname.tag());
    }
}
