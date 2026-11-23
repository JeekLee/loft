package com.jeeklee.loft.identity.application.support;

import static com.jeeklee.loft.identity.application.support.IdentityTestUsers.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ConflictException;
import org.junit.jupiter.api.Test;

/** The fake honours the {@code UserRepository.save} version contract like the JPA adapter does. */
class InMemoryUserRepositoryTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();

    @Test
    void saveAssignsAndIncrementsTheVersion() {
        User saved = users.save(user("me"));
        assertThat(saved.version()).isZero();

        User again = users.save(users.findById(saved.id()).orElseThrow());

        assertThat(again.version()).isEqualTo(1L);
        assertThat(users.findById(saved.id()).orElseThrow().version()).isEqualTo(1L);
    }

    @Test
    void savingAStaleCopyIsAConflict() {
        User saved = users.save(user("me"));
        User first = users.findById(saved.id()).orElseThrow();
        User stale = users.findById(saved.id()).orElseThrow();
        users.save(first);

        assertThatThrownBy(() -> users.save(stale))
                .isInstanceOfSatisfying(
                        ConflictException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.CONFLICT));
    }

    @Test
    void savingANeverSavedUserOverAStoredOneIsAConflict() {
        users.save(user("me"));

        assertThatThrownBy(() -> users.save(user("me"))).isInstanceOf(ConflictException.class);
    }
}
