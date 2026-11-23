package com.jeeklee.loft.identity.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.support.FixedRandom;
import com.jeeklee.loft.identity.application.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class GoogleLoginServiceTest {

    private static final Instant T0 = Instant.parse("2026-11-04T00:00:00Z");
    private static final String BOOTSTRAP = "owner@example.com";

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private Clock clock = Clock.fixed(T0, ZoneOffset.UTC);

    private GoogleLoginService service() {
        return new GoogleLoginService(users, new UserIdGenerator(clock, new FixedRandom()), clock);
    }

    private User login(GoogleAccount account, @Nullable String bootstrap) {
        return service().login(account, bootstrap);
    }

    @Test
    void registersANewUser() {
        User user = login(new GoogleAccount("sub-1", "a@example.com", true), BOOTSTRAP);

        assertThat(UUID.fromString(user.id().value()).version()).isEqualTo(7);
        assertThat(user.googleSubject()).isEqualTo("sub-1");
        assertThat(user.email()).isEqualTo("a@example.com");
        assertThat(user.role()).isEqualTo(Role.USER);
        assertThat(user.onboarded()).isFalse();
        assertThat(user.createdAt()).isEqualTo(T0);
        assertThat(users.findById(user.id())).isPresent();
    }

    @Test
    void reLoginUpdatesEmailAndKeepsTheSameUser() {
        User first = login(new GoogleAccount("sub-1", "a@example.com", true), BOOTSTRAP);
        clock = Clock.offset(clock, java.time.Duration.ofHours(1));

        User again = login(new GoogleAccount("sub-1", "renamed@example.com", true), BOOTSTRAP);

        assertThat(again.id()).isEqualTo(first.id());
        assertThat(again.email()).isEqualTo("renamed@example.com");
        assertThat(again.lastLoginAt()).isEqualTo(T0.plusSeconds(3600));
        assertThat(again.createdAt()).isEqualTo(T0);
        assertThat(users.size()).isEqualTo(1);
        assertThat(users.findById(first.id()).orElseThrow().email()).isEqualTo("renamed@example.com");
    }

    @Test
    void bootstrapEmailWithVerifiedFlagBecomesAdmin() {
        assertThat(login(new GoogleAccount("sub-1", BOOTSTRAP, true), BOOTSTRAP).role())
                .isEqualTo(Role.ADMIN);
    }

    @Test
    void bootstrapMatchIgnoresCaseAndSurroundingSpaces() {
        // Ruling R1: case-insensitive, trimmed on both sides.
        assertThat(login(new GoogleAccount("sub-1", "Owner@Example.COM", true), "  owner@example.com ")
                        .role())
                .isEqualTo(Role.ADMIN);
    }

    @Test
    void unverifiedBootstrapEmailStaysUser() {
        assertThat(login(new GoogleAccount("sub-1", BOOTSTRAP, false), BOOTSTRAP)
                        .role())
                .isEqualTo(Role.USER);
    }

    @Test
    void differentAddressStaysUser() {
        assertThat(login(new GoogleAccount("sub-1", "owner2@example.com", true), BOOTSTRAP)
                        .role())
                .isEqualTo(Role.USER);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void missingBootstrapMakesNobodyAdmin(@Nullable String bootstrap) {
        assertThat(login(new GoogleAccount("sub-1", BOOTSTRAP, true), bootstrap).role())
                .isEqualTo(Role.USER);
    }

    @Test
    void promotionIsIdempotentAndHappensOnReLogin() {
        User user = login(new GoogleAccount("sub-1", BOOTSTRAP, true), null);
        assertThat(user.role()).isEqualTo(Role.USER);

        assertThat(login(new GoogleAccount("sub-1", BOOTSTRAP, true), BOOTSTRAP).role())
                .isEqualTo(Role.ADMIN);
        assertThat(login(new GoogleAccount("sub-1", BOOTSTRAP, true), BOOTSTRAP).role())
                .isEqualTo(Role.ADMIN);
    }

    @Test
    void adminIsNotDemotedWhenTheBootstrapChanges() {
        login(new GoogleAccount("sub-1", BOOTSTRAP, true), BOOTSTRAP);

        assertThat(login(new GoogleAccount("sub-1", BOOTSTRAP, true), "someone-else@example.com")
                        .role())
                .isEqualTo(Role.ADMIN);
    }
}
