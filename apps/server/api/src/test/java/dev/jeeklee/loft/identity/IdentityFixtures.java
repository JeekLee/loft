package dev.jeeklee.loft.identity;

import dev.jeeklee.loft.identity.domain.model.GoogleAccount;
import dev.jeeklee.loft.identity.domain.model.Nickname;
import dev.jeeklee.loft.identity.domain.model.NicknameName;
import dev.jeeklee.loft.identity.domain.model.NicknameTag;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import java.time.Instant;
import java.util.UUID;

/** Users for identity integration tests. */
final class IdentityFixtures {

    /** Microsecond precision, like {@code timestamptz}, so round trips compare equal. */
    static final Instant NOW = Instant.parse("2026-11-04T09:15:30.123456Z");

    private IdentityFixtures() {}

    static User user(String subject) {
        return User.register(
                new UserId(UUID.randomUUID().toString()),
                new GoogleAccount(subject, subject + "@example.com", true),
                NOW);
    }

    static User userWithNickname(String subject, String name, int tag) {
        User user = user(subject);
        user.setNickname(new Nickname(NicknameName.of(name), NicknameTag.of(tag)));
        return user;
    }
}
