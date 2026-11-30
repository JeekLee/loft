package com.jeeklee.loft.identity.api.support;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import java.time.Clock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;

/**
 * Identity use cases over {@link InMemoryUserRepository} for web slice tests. Production wiring of these beans
 * (and the JPA repository) is U2's; this config never reaches the application context outside slices.
 */
@TestConfiguration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import({
    com.jeeklee.loft.identity.api.config.IdentityTokenConfig.class,
    com.jeeklee.loft.identity.api.auth.LoginLogout.class,
    com.jeeklee.loft.identity.api.auth.AuthController.class
})
public class IdentityTestConfig {
    @Bean
    com.jeeklee.loft.shared.support.security.properties.JwtProperties jwtProperties() {
        return new com.jeeklee.loft.shared.support.security.properties.JwtProperties(
                "test",
                java.util.Base64.getEncoder().encodeToString(new byte[32]),
                null,
                null,
                java.time.Duration.ofSeconds(30));
    }

    @Bean
    com.jeeklee.loft.shared.support.security.jwt.JwtResolver jwtResolver(
            com.jeeklee.loft.shared.support.security.properties.JwtProperties properties, Clock clock) {
        return new com.jeeklee.loft.shared.support.security.jwt.JwtResolver(properties, clock);
    }

    @Bean
    com.jeeklee.loft.shared.support.security.utils.CookieUtil cookieUtil() {
        return new com.jeeklee.loft.shared.support.security.utils.CookieUtil(false);
    }

    @Bean
    com.jeeklee.loft.identity.application.port.AuthAccounts authAccounts(UserRepository users) {
        return id -> users.findById(new com.jeeklee.loft.identity.domain.model.user.UserId(id))
                .map(user -> new com.jeeklee.loft.identity.application.dto.AuthAccount(
                        id, user.role().name(), 0, user.onboarded()));
    }

    @Bean
    com.jeeklee.loft.identity.api.auth.FamilyAuthAdmission familyAuthAdmission() {
        return family -> {};
    }

    @Bean
    com.jeeklee.loft.identity.application.service.TokenIssuance tokenIssuance(
            com.jeeklee.loft.identity.application.port.AuthAccounts accounts,
            com.jeeklee.loft.identity.application.port.RefreshFamilies families,
            com.jeeklee.loft.identity.application.port.AccessTokens tokens,
            Clock clock,
            AvatarService avatars,
            com.jeeklee.loft.identity.application.port.AuthAdmission admission) {
        return new com.jeeklee.loft.identity.application.service.TokenIssuance(
                accounts, families, tokens, clock, avatars, admission);
    }

    @Bean
    com.jeeklee.loft.identity.application.port.SocketLogins socketLogins() {
        return org.mockito.Mockito.mock(com.jeeklee.loft.identity.application.port.SocketLogins.class);
    }

    @Bean
    com.jeeklee.loft.identity.application.port.OAuthContexts oauthContexts() {
        var stored = new java.util.concurrent.ConcurrentHashMap<
                String, com.jeeklee.loft.identity.application.dto.OAuthContext>();
        return new com.jeeklee.loft.identity.application.port.OAuthContexts() {
            public void create(com.jeeklee.loft.identity.application.dto.OAuthContext context) {
                stored.put(context.stateDigest(), context);
            }

            public java.util.Optional<com.jeeklee.loft.identity.application.dto.OAuthContext> consume(
                    String state, String binding) {
                var found = stored.get(state);
                return found != null && found.bindingDigest().equals(binding) && stored.remove(state, found)
                        ? java.util.Optional.of(found)
                        : java.util.Optional.empty();
            }
        };
    }

    @Bean
    com.jeeklee.loft.identity.application.port.RefreshFamilies refreshFamilies() {
        var stored = new java.util.concurrent.ConcurrentHashMap<
                String, com.jeeklee.loft.identity.application.dto.RefreshFamily>();
        return new com.jeeklee.loft.identity.application.port.RefreshFamilies() {
            public void create(com.jeeklee.loft.identity.application.dto.RefreshFamily family) {
                stored.put(family.id(), family);
            }

            public java.util.Optional<com.jeeklee.loft.identity.application.dto.RefreshFamily> find(String id) {
                return java.util.Optional.ofNullable(stored.get(id));
            }

            public boolean verifies(String id, long generation, String digest) {
                var found = stored.get(id);
                return found != null
                        && found.generation() == generation
                        && found.digest().equals(digest);
            }

            public void rotate(String id, long generation, String digest, String successor) {
                stored.compute(id, (key, found) -> {
                    if (found == null
                            || found.generation() != generation
                            || !found.digest().equals(digest))
                        throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                                com.jeeklee.loft.identity.application.enums.AuthErrorCode.REFRESH_INVALID);
                    return new com.jeeklee.loft.identity.application.dto.RefreshFamily(
                            id,
                            found.userId(),
                            found.authVersion(),
                            found.createdAt(),
                            found.absoluteExpiresAt(),
                            generation + 1,
                            successor);
                });
            }

            public void revokeBearer(String id, long generation, String digest) {
                if (stored.containsKey(id) && !verifies(id, generation, digest))
                    throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                            com.jeeklee.loft.identity.application.enums.AuthErrorCode.REFRESH_INVALID);
                stored.remove(id);
            }

            public void revoke(String id) {
                stored.remove(id);
            }
        };
    }

    @Bean
    com.jeeklee.loft.identity.application.service.AccountPresentationService accountPresentationService(
            AccountService service) {
        return new com.jeeklee.loft.identity.application.service.AccountPresentationService(service);
    }

    @Bean
    com.jeeklee.loft.identity.application.service.GoogleLoginPresentationService googleLoginPresentationService(
            GoogleLoginService service) {
        return new com.jeeklee.loft.identity.application.service.GoogleLoginPresentationService(service);
    }

    @Bean
    InMemoryUserRepository inMemoryUserRepository() {
        return new InMemoryUserRepository();
    }

    @Bean
    GoogleLoginService googleLoginService(UserRepository users) {
        return IdentityFixtures.googleLogins(users);
    }

    @Bean
    NicknameService nicknameService(UserRepository users) {
        return IdentityFixtures.nicknames(users);
    }

    @Bean
    AvatarService avatarService(UserRepository users) {
        return IdentityFixtures.avatars(users);
    }

    @Bean
    AccountService accountService(UserRepository users, ApplicationEventPublisher events) {
        return new AccountService(users, events, fact -> {}, IdentityFixtures.CLOCK);
    }

    @Bean
    Clock clock() {
        return IdentityFixtures.CLOCK;
    }
}
