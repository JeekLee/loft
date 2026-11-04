package dev.jeeklee.loft.identity.api.support;

import dev.jeeklee.loft.identity.application.port.RandomPort;
import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.application.service.GoogleLoginService;
import dev.jeeklee.loft.identity.application.service.NicknameService;
import dev.jeeklee.loft.identity.application.service.UserIdGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Random;

/** Real identity use cases over an in-memory repository, for tests that run without U2's persistence. */
public final class IdentityFixtures {

    public static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private IdentityFixtures() {}

    public static RandomPort seededRandom() {
        Random random = new Random(42);
        return new RandomPort() {
            @Override
            public int nextInt(int bound) {
                return random.nextInt(bound);
            }

            @Override
            public long nextLong() {
                return random.nextLong();
            }
        };
    }

    public static GoogleLoginService googleLogins(UserRepository users) {
        return new GoogleLoginService(users, new UserIdGenerator(CLOCK, seededRandom()), CLOCK);
    }

    public static NicknameService nicknames(UserRepository users) {
        return new NicknameService(users, seededRandom(), event -> {});
    }
}
