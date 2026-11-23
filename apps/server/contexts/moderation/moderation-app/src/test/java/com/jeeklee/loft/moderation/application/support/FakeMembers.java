package com.jeeklee.loft.moderation.application.support;

import com.jeeklee.loft.moderation.application.port.Member;
import com.jeeklee.loft.moderation.application.port.MemberNickname;
import com.jeeklee.loft.moderation.application.port.Members;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Members held in a map; {@link #delete} simulates an account deletion. */
public final class FakeMembers implements Members {

    private final Map<MemberId, Member> members = new HashMap<>();

    public MemberId add(String name, String tag) {
        return put(name, tag, false);
    }

    public MemberId addAdmin(String name, String tag) {
        return put(name, tag, true);
    }

    public void delete(MemberId id) {
        members.remove(id);
    }

    private MemberId put(String name, String tag, boolean admin) {
        MemberId id = MemberId.of(UUID.randomUUID());
        members.put(id, new Member(id, new MemberNickname(name, tag), admin));
        return id;
    }

    @Override
    public Optional<Member> find(MemberId id) {
        return Optional.ofNullable(members.get(id));
    }

    @Override
    public Map<MemberId, Member> findAll(Collection<MemberId> ids) {
        Map<MemberId, Member> found = new HashMap<>();
        for (MemberId id : ids) {
            Member member = members.get(id);
            if (member != null) {
                found.put(id, member);
            }
        }
        return found;
    }
}
