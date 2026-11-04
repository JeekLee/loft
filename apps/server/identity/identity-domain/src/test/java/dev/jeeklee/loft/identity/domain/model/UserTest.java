package dev.jeeklee.loft.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

    private static final UserId ID = new UserId("01890a5d-ac96-774b-bcce-b302099a8057");
    private static final Instant T0 = Instant.parse("2026-11-04T00:00:00Z");

    @Test
    void registerStartsAsUserWithoutNickname() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);

        assertThat(user.id()).isEqualTo(ID);
        assertThat(user.googleSubject()).isEqualTo("sub-1");
        assertThat(user.email()).isEqualTo("a@example.com");
        assertThat(user.role()).isEqualTo(Role.USER);
        assertThat(user.nickname()).isEmpty();
        assertThat(user.onboarded()).isFalse();
        assertThat(user.createdAt()).isEqualTo(T0);
        assertThat(user.lastLoginAt()).isEqualTo(T0);
        assertThat(user.version()).isNull();
    }

    @Test
    void restoreKeepsTheStoredVersion() {
        User user = User.restore(ID, "sub-1", "a@example.com", Role.ADMIN, null, T0, T0, 3L);

        assertThat(user.version()).isEqualTo(3L);
        assertThat(user.role()).isEqualTo(Role.ADMIN);
    }

    @Test
    void recordLoginUpdatesEmailAndTime() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);
        Instant later = T0.plusSeconds(60);

        user.recordLogin(new GoogleAccount("sub-1", "b@example.com", true), later);

        assertThat(user.email()).isEqualTo("b@example.com");
        assertThat(user.lastLoginAt()).isEqualTo(later);
        assertThat(user.createdAt()).isEqualTo(T0);
    }

    @Test
    void recordLoginRejectsAnotherGoogleAccount() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);

        assertThatThrownBy(() -> user.recordLogin(new GoogleAccount("sub-2", "a@example.com", true), T0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void promoteToAdminIsIdempotent() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);

        user.promoteToAdmin();
        user.promoteToAdmin();

        assertThat(user.role()).isEqualTo(Role.ADMIN);
    }

    @Test
    void setNicknameOnboards() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);
        Nickname nickname = new Nickname(NicknameName.of("루나"), NicknameTag.of(7));

        user.setNickname(nickname);

        assertThat(user.nickname()).contains(nickname);
        assertThat(user.onboarded()).isTrue();
    }

    @Test
    void userIdMustBeAUuid() {
        assertThatThrownBy(() -> new UserId("not-a-uuid")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void googleAccountNeedsSubjectAndEmail() {
        assertThatThrownBy(() -> new GoogleAccount(" ", "a@example.com", true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GoogleAccount("sub", "", true)).isInstanceOf(IllegalArgumentException.class);
    }
}
