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
public class IdentityTestConfig {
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
