package com.jeeklee.loft.identity.application.service;

import static com.jeeklee.loft.identity.application.support.IdentityTestUsers.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.application.event.NicknameChangedEvent;
import com.jeeklee.loft.identity.application.repository.NicknameAlreadyTakenException;
import com.jeeklee.loft.identity.application.support.FixedRandom;
import com.jeeklee.loft.identity.application.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.Nickname;
import com.jeeklee.loft.identity.domain.model.NicknameName;
import com.jeeklee.loft.identity.domain.model.NicknameTag;
import com.jeeklee.loft.identity.domain.model.User;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NicknameServiceTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final List<Object> published = new ArrayList<>();

    private NicknameService service(int... randomTags) {
        return new NicknameService(users, new FixedRandom(randomTags), published::add);
    }

    private static Nickname nickname(String name, int tag) {
        return new Nickname(NicknameName.of(name), NicknameTag.of(tag));
    }

    @Test
    void firstNicknameGetsARandomTag() {
        User me = user("me");
        users.put(me);

        User saved = service(1234).set(me.id(), "  루  나 ");

        assertThat(saved.nickname()).contains(nickname("루 나", 1234));
        assertThat(saved.onboarded()).isTrue();
        assertThat(users.findById(me.id()).orElseThrow().nickname()).contains(nickname("루 나", 1234));
        assertThat(published).containsExactly(new NicknameChangedEvent(me.id(), "루 나", "1234"));
    }

    @Test
    void sameNameAvoidsTagsTakenByOthers() {
        User other = user("other");
        other.setNickname(nickname("Luna", 1234));
        users.put(other);
        User me = user("me");
        users.put(me);

        // The key is case-insensitive, so "luna" collides with "Luna".
        User saved = service(1234, 77).set(me.id(), "luna");

        assertThat(saved.nickname()).contains(nickname("luna", 77));
    }

    @Test
    void renameKeepsTheTagWhenFree() {
        User me = user("me");
        me.setNickname(nickname("루나", 42));
        users.put(me);

        User saved = service(9999).set(me.id(), "별빛");

        assertThat(saved.nickname()).contains(nickname("별빛", 42));
        assertThat(published).containsExactly(new NicknameChangedEvent(me.id(), "별빛", "0042"));
    }

    @Test
    void renameToTheSameKeyKeepsTheOwnTag() {
        User me = user("me");
        me.setNickname(nickname("luna", 42));
        users.put(me);

        User saved = service(9999).set(me.id(), "LUNA");

        assertThat(saved.nickname()).contains(nickname("LUNA", 42));
        // The key is the same but the shown name is not: other people must see the new spelling.
        assertThat(published).containsExactly(new NicknameChangedEvent(me.id(), "LUNA", "0042"));
    }

    /** M1 review m6: setting the very same name (and so the same tag) changes nothing others see. */
    @Test
    void settingTheSameNicknameAgainPublishesNothing() {
        User me = user("me");
        me.setNickname(nickname("루나", 42));
        users.put(me);

        User saved = service(9999).set(me.id(), " 루나 ");

        assertThat(saved.nickname()).contains(nickname("루나", 42));
        assertThat(published).isEmpty();
    }

    @Test
    void renameGetsANewTagWhenTheOldOneIsTakenForTheNewName() {
        User other = user("other");
        other.setNickname(nickname("별빛", 42));
        users.put(other);
        User me = user("me");
        me.setNickname(nickname("루나", 42));
        users.put(me);

        User saved = service(42, 500).set(me.id(), "별빛");

        assertThat(saved.nickname()).contains(nickname("별빛", 500));
    }

    @Test
    void retriesOnceWithFreshTakenTagsAfterAUniqueConflict() {
        User me = user("me");
        users.put(me);
        // A concurrent writer grabs 1234 between our read of the taken tags and our save.
        users.beforeNextSave(repo -> {
            User racer = user("racer");
            racer.setNickname(nickname("루나", 1234));
            repo.put(racer);
        });

        User saved = service(1234, 1234, 555).set(me.id(), "루나");

        assertThat(saved.nickname()).contains(nickname("루나", 555));
        assertThat(users.saves()).isEqualTo(2);
        assertThat(published).containsExactly(new NicknameChangedEvent(me.id(), "루나", "0555"));
    }

    @Test
    void secondConflictBecomesA409() {
        User me = user("me");
        users.put(me);
        users.beforeNextSave(repo -> {
            User racer = user("racer1");
            racer.setNickname(nickname("루나", 1234));
            repo.put(racer);
            repo.beforeNextSave(again -> {
                User racer2 = user("racer2");
                racer2.setNickname(nickname("루나", 555));
                again.put(racer2);
            });
        });

        assertThatThrownBy(() -> service(1234, 1234, 555).set(me.id(), "루나"))
                .isInstanceOf(AbstractException.class)
                .hasCauseInstanceOf(NicknameAlreadyTakenException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(CommonErrorCode.CONFLICT);
        assertThat(users.findById(me.id()).orElseThrow().onboarded()).isFalse();
        assertThat(published).isEmpty();
    }

    @Test
    void invalidNameIsRejectedBeforeAnyWrite() {
        User me = user("me");
        users.put(me);

        assertThatThrownBy(() -> service(1).set(me.id(), "!"))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(IdentityErrorCode.INVALID_NICKNAME);
        assertThat(users.saves()).isZero();
        assertThat(published).isEmpty();
    }

    @Test
    void unknownUserIsNotFound() {
        assertThatThrownBy(() -> service(1).set(new UserId("01890a5d-ac96-774b-bcce-b302099a8057"), "루나"))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(IdentityErrorCode.USER_NOT_FOUND);
        assertThat(published).isEmpty();
    }
}
