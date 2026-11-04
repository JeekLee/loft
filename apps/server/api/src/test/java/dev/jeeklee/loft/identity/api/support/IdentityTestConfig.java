package dev.jeeklee.loft.identity.api.support;

import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.application.service.AccountService;
import dev.jeeklee.loft.identity.application.service.GoogleLoginService;
import dev.jeeklee.loft.identity.application.service.NicknameService;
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
    AccountService accountService(UserRepository users, ApplicationEventPublisher events) {
        return new AccountService(users, events);
    }

    @Bean
    Clock clock() {
        return IdentityFixtures.CLOCK;
    }
}
