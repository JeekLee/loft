package com.jeeklee.loft.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.identity.domain.model.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.Nickname;
import com.jeeklee.loft.identity.domain.model.Role;
import com.jeeklee.loft.identity.domain.model.User;
import com.jeeklee.loft.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The identity use cases are wired as beans against PostgreSQL (ruling R12). */
@IntegrationTest
class IdentityServicesIT {

    @Autowired
    GoogleLoginService login;

    @Autowired
    NicknameService nicknames;

    @Autowired
    AccountService accounts;

    @Autowired
    UserRepository users;

    @Test
    void firstLoginRegistersAUserWithAVersion7Id() {
        User user = login.login(new GoogleAccount("google-1", "a@example.com", true), null);

        assertThat(UUID.fromString(user.id().value()).version()).isEqualTo(7);
        assertThat(users.findByGoogleSubject("google-1")).map(User::id).contains(user.id());
    }

    @Test
    void laterLoginUpdatesTheSameUserAndAppliesTheBootstrap() {
        User first = login.login(new GoogleAccount("google-1", "a@example.com", true), null);

        User again = login.login(new GoogleAccount("google-1", "Boss@Example.com", true), "boss@example.com");

        assertThat(again.id()).isEqualTo(first.id());
        User stored = users.findById(first.id()).orElseThrow();
        assertThat(stored.email()).isEqualTo("Boss@Example.com");
        assertThat(stored.role()).isEqualTo(Role.ADMIN);
    }

    @Test
    void nicknameIsStoredAndTheTagSurvivesARename() {
        User user = login.login(new GoogleAccount("google-1", "a@example.com", true), null);

        User named = nicknames.set(user.id(), "Luna");
        User renamed = nicknames.set(user.id(), "Moon");

        Nickname stored = users.findById(user.id()).orElseThrow().nickname().orElseThrow();
        assertThat(stored.name().value()).isEqualTo("Moon");
        assertThat(stored.tag()).isEqualTo(named.nickname().orElseThrow().tag());
        assertThat(renamed.nickname()).contains(stored);
    }

    @Test
    void deleteRemovesTheUser() {
        User user = login.login(new GoogleAccount("google-1", "a@example.com", true), null);

        accounts.delete(user.id());

        assertThat(users.findById(user.id())).isEmpty();
    }
}
