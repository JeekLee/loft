package com.jeeklee.loft.identity.application.service;

import static com.jeeklee.loft.identity.application.support.IdentityTestUsers.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.application.event.AvatarChangedEvent;
import com.jeeklee.loft.identity.application.support.FakeAvatarCatalog;
import com.jeeklee.loft.identity.application.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AvatarServiceTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final List<Object> published = new ArrayList<>();
    private final AvatarService service = new AvatarService(users, new FakeAvatarCatalog(), published::add);

    @Test
    void validAppearanceIsSavedAndAnnouncedOnce() {
        User me = user("me");
        users.put(me);

        User saved = service.set(me.id(), FakeAvatarCatalog.OTHER);

        assertThat(saved.avatarIfSet()).contains(FakeAvatarCatalog.OTHER);
        assertThat(users.findById(me.id()).orElseThrow().avatarIfSet()).contains(FakeAvatarCatalog.OTHER);
        assertThat(published).containsExactly(new AvatarChangedEvent(me.id(), FakeAvatarCatalog.OTHER));
    }

    @Test
    void settingTheSameAppearanceAgainIsNotAnnounced() {
        User me = user("me").changeAvatar(FakeAvatarCatalog.OTHER);
        users.put(me);
        int savesBefore = users.saves();

        User saved = service.set(me.id(), FakeAvatarCatalog.OTHER);

        assertThat(saved.avatarIfSet()).contains(FakeAvatarCatalog.OTHER);
        assertThat(published).isEmpty();
        assertThat(users.saves()).isEqualTo(savesBefore);
    }

    @Test
    void changingTheAppearanceIsAnnouncedWithTheNewLook() {
        User me = user("me").changeAvatar(FakeAvatarCatalog.DEFAULT);
        users.put(me);

        service.set(me.id(), FakeAvatarCatalog.OTHER);

        assertThat(published).containsExactly(new AvatarChangedEvent(me.id(), FakeAvatarCatalog.OTHER));
    }

    @ParameterizedTest
    @EnumSource(AvatarAxis.class)
    void anUnknownIdOnAnyAxisIsRejectedWithoutSaving(AvatarAxis axis) {
        User me = user("me");
        users.put(me);

        assertThatThrownBy(() -> service.set(me.id(), FakeAvatarCatalog.OTHER.withOption(axis, "nope")))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.UNKNOWN_AVATAR_OPTION));
        assertThat(users.findById(me.id()).orElseThrow().avatarIfSet()).isEmpty();
        assertThat(published).isEmpty();
    }

    @Test
    void unknownUserIsNotFound() {
        UserId ghost = user("ghost").id();

        assertThatThrownBy(() -> service.set(ghost, FakeAvatarCatalog.OTHER))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.USER_NOT_FOUND));
    }

    @Test
    void resolveKeepsKnownIdsAndReplacesDroppedOnesWithTheDefault() {
        // RF5 / ruling R11: a manifest update dropped "bob-x" and "neon"; the rest of the stored look stays.
        AvatarAppearance stored = new AvatarAppearance("tone-2", "bob-x", "mint", "hoodie", "neon");

        assertThat(service.resolve(stored)).isEqualTo(new AvatarAppearance("tone-2", "bob", "mint", "hoodie", "none"));
        assertThat(service.resolve(FakeAvatarCatalog.OTHER)).isEqualTo(FakeAvatarCatalog.OTHER);
    }

    @Test
    void appearanceOfResolvesTheStoredLookAndIsEmptyBeforeTheAvatarStep() {
        User stale = user("stale").changeAvatar(FakeAvatarCatalog.OTHER.withOption(AvatarAxis.OUTFIT, "gone"));
        User fresh = user("fresh");
        users.put(stale);
        users.put(fresh);

        assertThat(service.appearanceOf(stale.id()))
                .contains(FakeAvatarCatalog.OTHER.withOption(AvatarAxis.OUTFIT, "tee"));
        assertThat(service.appearanceOf(fresh.id())).isEmpty();
    }
}
