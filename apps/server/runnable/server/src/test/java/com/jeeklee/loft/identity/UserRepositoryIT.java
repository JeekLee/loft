package com.jeeklee.loft.identity;

import static com.jeeklee.loft.identity.StoredUserFixtures.NOW;
import static com.jeeklee.loft.identity.StoredUserFixtures.user;
import static com.jeeklee.loft.identity.StoredUserFixtures.userWithNickname;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.application.exception.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ConflictException;
import com.jeeklee.loft.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class UserRepositoryIT {

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void savesAndLoadsAUserWithoutNickname() {
        User saved = users.save(user("sub-1"));

        User loaded = users.findById(saved.id()).orElseThrow();

        assertThat(loaded.id()).isEqualTo(saved.id());
        assertThat(loaded.googleSubject()).isEqualTo("sub-1");
        assertThat(loaded.email()).isEqualTo("sub-1@example.com");
        assertThat(loaded.role()).isEqualTo(Role.USER);
        assertThat(loaded.nicknameIfSet()).isEmpty();
        assertThat(loaded.onboarded()).isFalse();
        assertThat(loaded.createdAt()).isEqualTo(NOW);
        assertThat(loaded.lastLoginAt()).isEqualTo(NOW);
        assertThat(users.findByGoogleSubject("sub-1")).map(User::id).contains(saved.id());
    }

    @Test
    void savesAndLoadsANickname() {
        User saved = users.save(userWithNickname("sub-1", "Luna  Moon", 42));

        User loaded = users.findById(saved.id()).orElseThrow();

        assertThat(loaded.nicknameIfSet()).hasValueSatisfying(n -> {
            assertThat(n.name().value()).isEqualTo("Luna Moon");
            assertThat(n.tag()).isEqualTo(NicknameTag.of(42));
            assertThat(n.display()).isEqualTo("Luna Moon#0042");
        });
        assertThat(jdbc.queryForMap("select nickname_name, nickname_key, nickname_tag from loft.users"))
                .containsEntry("nickname_name", "Luna Moon")
                .containsEntry("nickname_key", "luna moon")
                .containsEntry("nickname_tag", "0042");
    }

    @Test
    void savesAndLoadsAnAvatar() {
        AvatarAppearance look = new AvatarAppearance("tone-3", "ponytail", "rose", "overalls", "headphones");
        User saved = users.save(user("sub-1").changeAvatar(look));

        assertThat(users.findById(saved.id()).orElseThrow().avatarIfSet()).contains(look);
        assertThat(jdbc.queryForMap("select avatar_skin, avatar_hair_style, avatar_hair_color, avatar_outfit,"
                        + " avatar_accessory from loft.users"))
                .containsEntry("avatar_skin", "tone-3")
                .containsEntry("avatar_hair_style", "ponytail")
                .containsEntry("avatar_hair_color", "rose")
                .containsEntry("avatar_outfit", "overalls")
                .containsEntry("avatar_accessory", "headphones");
    }

    @Test
    void avatarColumnsAreAllOrNone() {
        User saved = users.save(user("sub-1"));

        assertThatThrownBy(() -> jdbc.update(
                        "update loft.users set avatar_skin = 'tone-1' where id = ?",
                        saved.id().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void updatesAnExistingUser() {
        User user = users.save(user("sub-1"));
        assertThat(user.version()).isNotNull();

        users.save(user.recordLogin(new GoogleAccount("sub-1", "new@example.com", true), NOW.plusSeconds(60))
                .promoteToAdmin());

        User loaded = users.findById(user.id()).orElseThrow();
        assertThat(loaded.email()).isEqualTo("new@example.com");
        assertThat(loaded.role()).isEqualTo(Role.ADMIN);
        assertThat(loaded.lastLoginAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(loaded.createdAt()).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("select count(*) from loft.users", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void aStaleCopyCannotOverwriteANewerSave() {
        UserId id = users.save(user("sub-1")).id();
        User first = users.findById(id).orElseThrow();
        User stale = users.findById(id).orElseThrow();
        users.save(first.changeNickname(new Nickname(NicknameName.of("Luna"), NicknameTag.of(1))));

        assertThatThrownBy(() -> users.save(stale.promoteToAdmin()))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.CONFLICT)
                .hasCauseInstanceOf(OptimisticLockingFailureException.class);
        User stored = users.findById(id).orElseThrow();
        assertThat(stored.nicknameIfSet()).isPresent();
        assertThat(stored.role()).isEqualTo(Role.USER);
    }

    @Test
    void findsMissingUsersAsEmpty() {
        assertThat(users.findById(new UserId(UUID.randomUUID().toString()))).isEmpty();
        assertThat(users.findByGoogleSubject("nobody")).isEmpty();
    }

    @Test
    void findsManyByIdSkippingMissingOnes() {
        User a = users.save(user("many-a"));
        User b = users.save(user("many-b"));
        UserId missing = new UserId(UUID.randomUUID().toString());

        assertThat(users.findAllById(java.util.List.of(a.id(), missing, b.id(), a.id())))
                .extracting(User::id)
                .containsExactlyInAnyOrder(a.id(), b.id());
        assertThat(users.findAllById(java.util.List.of())).isEmpty();
    }

    @Test
    void findsTakenTagsByNameKeyAcrossCase() {
        users.save(userWithNickname("a", "Luna", 1));
        users.save(userWithNickname("b", "luna", 2));
        users.save(userWithNickname("c", "Lunar", 3));
        users.save(user("d"));

        assertThat(users.findTakenTags("luna")).containsExactlyInAnyOrder(NicknameTag.of(1), NicknameTag.of(2));
        assertThat(users.findTakenTags("nobody")).isEmpty();
    }

    @Test
    void sameNameKeyAndTagTwiceIsNicknameAlreadyTaken() {
        User first = users.save(userWithNickname("a", "Luna", 7));

        assertThatThrownBy(() -> users.save(userWithNickname("b", "LUNA", 7)))
                .isInstanceOf(NicknameAlreadyTakenException.class)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);

        assertThat(users.findTakenTags("luna")).containsExactly(NicknameTag.of(7));
        assertThat(users.findByGoogleSubject("b")).isEmpty();
        assertThat(users.findById(first.id())).isPresent();
    }

    @Test
    void sameGoogleSubjectTwiceIsConflict() {
        // KI-007(2): two concurrent first logins of one Google account both see "no user" and both insert.
        User first = users.save(user("same-subject"));

        assertThatThrownBy(() -> users.save(user("same-subject")))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.CONFLICT)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);

        assertThat(users.findByGoogleSubject("same-subject")).map(User::id).contains(first.id());
        assertThat(jdbc.queryForObject("select count(*) from loft.users", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void otherConstraintViolationsAreNotTranslated() {
        UserId id = new UserId(UUID.randomUUID().toString());
        users.save(User.register(id, new GoogleAccount("a", "a@example.com", true), NOW));

        assertThatThrownBy(() -> users.save(User.register(id, new GoogleAccount("b", "b@example.com", true), NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(NicknameAlreadyTakenException.class);
    }

    @Test
    void nicknameColumnsAreAllOrNone() {
        assertThatThrownBy(() -> jdbc.update("insert into loft.users (id, google_subject, email, role, nickname_tag,"
                        + " created_at, last_login_at, version) values ('" + UUID.randomUUID()
                        + "', 's', 'e@example.com', 'USER', '0001', now(), now(), 0)"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("users_nickname_all_or_none_ck");
    }

    @Test
    void deletesAUserAndIgnoresAMissingOne() {
        User user = users.save(user("sub-1"));

        users.delete(user.id());
        users.delete(user.id());

        assertThat(users.findById(user.id())).isEmpty();
    }
}
