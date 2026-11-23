package com.jeeklee.loft.identity;

import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.time.Instant;
import java.util.UUID;

/** Users for identity integration tests. */
final class StoredUserFixtures {

    /** Microsecond precision, like {@code timestamptz}, so round trips compare equal. */
    static final Instant NOW = Instant.parse("2026-11-04T09:15:30.123456Z");

    private StoredUserFixtures() {}

    static User user(String subject) {
        return User.register(
                new UserId(UUID.randomUUID().toString()),
                new GoogleAccount(subject, subject + "@example.com", true),
                NOW);
    }

    static User userWithNickname(String subject, String name, int tag) {
        return user(subject).changeNickname(new Nickname(NicknameName.of(name), NicknameTag.of(tag)));
    }
}
