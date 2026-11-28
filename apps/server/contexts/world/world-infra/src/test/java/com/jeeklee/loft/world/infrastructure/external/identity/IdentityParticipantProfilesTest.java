package com.jeeklee.loft.world.infrastructure.external.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.port.AvatarCatalog;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class IdentityParticipantProfilesTest {

    private static final String ID = "0190f0f0-0000-7000-8000-000000000001";
    private static final AvatarAppearance DEFAULT = new AvatarAppearance("tone-2", "short", "brown", "tee", "none");
    private static final Nickname LUNA = new Nickname(NicknameName.of("루나"), NicknameTag.of(42));

    private final Map<UserId, User> stored = new HashMap<>();
    private final StubUsers users = new StubUsers(stored);
    private final IdentityParticipantProfiles profiles =
            new IdentityParticipantProfiles(new com.jeeklee.loft.identity.api.internal.WorldProfilesAdapter(
                    new com.jeeklee.loft.identity.application.service.UserQueries(users),
                    new AvatarService(users, new Catalog(), event -> {})));

    @Test
    void theProfileIsTheNicknameAndTheStoredLook() {
        store(LUNA, new AvatarAppearance("tone-4", "bob", "black", "hoodie", "glasses"));

        assertThat(profiles.find(new ParticipantId(ID)))
                .contains(new Profile("루나", "0042", new Appearance("tone-4", "bob", "black", "hoodie", "glasses")));
    }

    @Test
    void anIdTheManifestDroppedShowsAsThatAxisDefault() {
        store(LUNA, new AvatarAppearance("tone-4", "retired-hair", "black", "hoodie", "glasses"));

        assertThat(profiles.find(new ParticipantId(ID)).map(Profile::appearance))
                .contains(new Appearance("tone-4", "short", "black", "hoodie", "glasses"));
    }

    @Test
    void anUnknownOrNotOnboardedUserHasNoProfile() {
        assertThat(profiles.find(new ParticipantId(ID))).isEmpty();
        store(null, DEFAULT);
        assertThat(profiles.find(new ParticipantId(ID))).isEmpty();
        store(LUNA, null);
        assertThat(profiles.find(new ParticipantId(ID))).isEmpty();
    }

    private void store(Nickname nickname, AvatarAppearance avatar) {
        Instant now = Instant.parse("2026-11-04T00:00:00Z");
        stored.put(
                new UserId(ID),
                User.restore(new UserId(ID), "sub", "a@example.com", Role.USER, nickname, avatar, now, now, 0L));
    }

    /** Every id except "retired-hair" exists. */
    private static final class Catalog implements AvatarCatalog {
        @Override
        public boolean hasOption(AvatarAxis axis, String id) {
            return !id.equals("retired-hair");
        }

        @Override
        public AvatarAppearance defaultAppearance() {
            return DEFAULT;
        }
    }

    private record StubUsers(Map<UserId, User> users) implements UserRepository {
        @Override
        public Optional<User> findById(UserId id) {
            return Optional.ofNullable(users.get(id));
        }

        @Override
        public Optional<User> findByGoogleSubject(String googleSubject) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<NicknameTag> findTakenTags(String nameKey) {
            throw new UnsupportedOperationException();
        }

        @Override
        public User save(User user) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(UserId id) {
            throw new UnsupportedOperationException();
        }
    }
}
