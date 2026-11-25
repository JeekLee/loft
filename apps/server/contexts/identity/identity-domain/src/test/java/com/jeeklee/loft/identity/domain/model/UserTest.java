package com.jeeklee.loft.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.OnboardingStep;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

    private static final UserId ID = new UserId("01890a5d-ac96-774b-bcce-b302099a8057");
    private static final Instant T0 = Instant.parse("2026-11-04T00:00:00Z");
    private static final AvatarAppearance LOOK = new AvatarAppearance("tone-1", "bob", "plum", "tee", "none");

    @Test
    void registerStartsAsUserWithoutNickname() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);

        assertThat(user.id()).isEqualTo(ID);
        assertThat(user.googleSubject()).isEqualTo("sub-1");
        assertThat(user.email()).isEqualTo("a@example.com");
        assertThat(user.role()).isEqualTo(Role.USER);
        assertThat(user.nicknameIfSet()).isEmpty();
        assertThat(user.onboarded()).isFalse();
        assertThat(user.createdAt()).isEqualTo(T0);
        assertThat(user.lastLoginAt()).isEqualTo(T0);
        assertThat(user.version()).isNull();
    }

    @Test
    void restoreKeepsTheStoredVersion() {
        User user = User.restore(ID, "sub-1", "a@example.com", Role.ADMIN, null, LOOK, T0, T0, 3L);

        assertThat(user.version()).isEqualTo(3L);
        assertThat(user.role()).isEqualTo(Role.ADMIN);
        assertThat(user.avatarIfSet()).contains(LOOK);
    }

    @Test
    void recordLoginReturnsACopyWithNewEmailAndTime() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);
        Instant later = T0.plusSeconds(60);

        User loggedIn = user.recordLogin(new GoogleAccount("sub-1", "b@example.com", true), later);

        assertThat(loggedIn.email()).isEqualTo("b@example.com");
        assertThat(loggedIn.lastLoginAt()).isEqualTo(later);
        assertThat(loggedIn.createdAt()).isEqualTo(T0);
        assertThat(loggedIn.id()).isEqualTo(ID);
        assertThat(loggedIn.googleSubject()).isEqualTo("sub-1");
        assertThat(loggedIn.role()).isEqualTo(Role.USER);
        assertThat(loggedIn.nicknameIfSet()).isEmpty();
        // Immutable: the original is untouched.
        assertThat(user.email()).isEqualTo("a@example.com");
        assertThat(user.lastLoginAt()).isEqualTo(T0);
    }

    @Test
    void recordLoginRejectsAnotherGoogleAccount() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);

        assertThatThrownBy(() -> user.recordLogin(new GoogleAccount("sub-2", "a@example.com", true), T0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void promoteToAdminIsIdempotentAndLeavesTheOriginal() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);

        User admin = user.promoteToAdmin().promoteToAdmin();

        assertThat(admin.role()).isEqualTo(Role.ADMIN);
        assertThat(admin.email()).isEqualTo("a@example.com");
        assertThat(user.role()).isEqualTo(Role.USER);
    }

    @Test
    void changeNicknameSetsTheNicknameOnACopy() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);
        Nickname nickname = new Nickname(NicknameName.of("루나"), NicknameTag.of(7));

        User onboarded = user.changeNickname(nickname);

        assertThat(onboarded.nicknameIfSet()).contains(nickname);
        assertThat(user.nicknameIfSet()).isEmpty();
    }

    @Test
    void onboardedNeedsBothNicknameAndAvatar() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0);
        Nickname nickname = new Nickname(NicknameName.of("루나"), NicknameTag.of(7));

        assertThat(user.avatarIfSet()).isEmpty();
        assertThat(user.onboardingStep()).isEqualTo(OnboardingStep.NICKNAME);
        assertThat(user.changeAvatar(LOOK).onboardingStep()).isEqualTo(OnboardingStep.NICKNAME);
        assertThat(user.changeAvatar(LOOK).onboarded()).isFalse();
        User named = user.changeNickname(nickname);
        assertThat(named.onboardingStep()).isEqualTo(OnboardingStep.AVATAR);
        assertThat(named.onboarded()).isFalse();

        User done = named.changeAvatar(LOOK);

        assertThat(done.avatarIfSet()).contains(LOOK);
        assertThat(done.nicknameIfSet()).contains(nickname);
        assertThat(done.onboardingStep()).isEqualTo(OnboardingStep.COMPLETE);
        assertThat(done.onboarded()).isTrue();
        assertThat(named.avatarIfSet()).isEmpty();
    }

    @Test
    void stateChangesKeepTheAvatar() {
        User user = User.register(ID, new GoogleAccount("sub-1", "a@example.com", true), T0)
                .changeAvatar(LOOK);

        assertThat(user.recordLogin(new GoogleAccount("sub-1", "b@example.com", true), T0)
                        .avatarIfSet())
                .contains(LOOK);
        assertThat(user.promoteToAdmin().avatarIfSet()).contains(LOOK);
        assertThat(user.changeNickname(new Nickname(NicknameName.of("Luna"), NicknameTag.of(1)))
                        .avatarIfSet())
                .contains(LOOK);
    }

    @Test
    void stateChangesKeepTheLoadedVersion() {
        // A copy still carries the version it was loaded from, so saving it from a stale load is rejected.
        User stored = User.restore(ID, "sub-1", "a@example.com", Role.USER, null, null, T0, T0, 3L);

        assertThat(stored.recordLogin(new GoogleAccount("sub-1", "b@example.com", true), T0.plusSeconds(1))
                        .version())
                .isEqualTo(3L);
        assertThat(stored.promoteToAdmin().version()).isEqualTo(3L);
        assertThat(stored.changeNickname(new Nickname(NicknameName.of("Luna"), NicknameTag.of(1)))
                        .version())
                .isEqualTo(3L);
        assertThat(stored.changeAvatar(LOOK).version()).isEqualTo(3L);
    }

    @Test
    void canonicalConstructorRejectsMissingFields() {
        // The record's canonical constructor names missing required fields and accepts nullable state.
        assertThatThrownBy(() -> new User(ID, "sub-1", null, Role.USER, null, null, T0, T0, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("email is marked non-null but is null");
        assertThat(new User(ID, "sub-1", "a@example.com", Role.USER, null, null, T0, T0, null).onboardingStep())
                .isEqualTo(OnboardingStep.NICKNAME);
        assertThat(new User(ID, "sub-1", "a@example.com", Role.USER, null, null, T0, T0, null).avatar())
                .isNull();
        assertThatThrownBy(() -> new User(ID, "sub-1", "a@example.com", null, null, null, T0, T0, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("role is marked non-null but is null");
    }

    @Test
    void toStringLeavesOutPersonalData() {
        User user = User.register(ID, new GoogleAccount("sub-secret", "secret@example.com", true), T0)
                .changeNickname(new Nickname(NicknameName.of("루나"), NicknameTag.of(7)));

        assertThat(user.toString())
                .contains(ID.value())
                .contains("USER")
                .doesNotContain("secret@example.com")
                .doesNotContain("sub-secret");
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
