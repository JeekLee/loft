package com.jeeklee.loft.social.application.support;

import com.jeeklee.loft.social.application.port.SocialMembers;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** Account and nickname test double; onboarding is independent of account existence. */
public final class FakeMembers implements SocialMembers {
    private final Set<UserId> accounts = new HashSet<>();
    private final Map<UserId, Nickname> names = new HashMap<>();

    public UserId add(String name, String tag) {
        UserId id = addAccount();
        names.put(id, new Nickname(name, tag));
        return id;
    }

    public UserId addAccount() {
        UserId id = new UserId(UUID.randomUUID());
        accounts.add(id);
        return id;
    }

    public void delete(UserId id) {
        accounts.remove(id);
        names.remove(id);
    }

    public Optional<UserId> account(UserId id) {
        return accounts.contains(id) ? Optional.of(id) : Optional.empty();
    }

    public Map<UserId, Nickname> nicknames(Collection<UserId> ids) {
        Map<UserId, Nickname> result = new HashMap<>();
        for (UserId id : ids) {
            Nickname n = names.get(id);
            if (n != null) result.put(id, n);
        }
        return result;
    }

    public Optional<Nickname> onboardedNickname(UserId id) {
        return Optional.ofNullable(names.get(id));
    }

    public Optional<Member> find(UserId id) {
        return Optional.empty();
    }

    public Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle) {
        return Optional.empty();
    }
}
