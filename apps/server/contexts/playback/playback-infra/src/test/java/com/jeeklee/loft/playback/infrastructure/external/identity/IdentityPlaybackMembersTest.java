package com.jeeklee.loft.playback.infrastructure.external.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.playback.application.port.PlaybackMembers.Member;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The real identity adapter (review P5 M1): the adder name snapshot is the nickname's name only, never
 * {@code name#tag} (design spec §7: the tag shows on hover only; review P5 I1), and the role is the stored one.
 */
class IdentityPlaybackMembersTest {

    private static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");
    private static final String LUNA = "00000000-0000-7000-8000-000000000001";
    private static final String BOSS = "00000000-0000-7000-8000-000000000002";
    private static final String NEW = "00000000-0000-7000-8000-000000000003";

    private final Users users = new Users();
    private final IdentityPlaybackMembers members =
            new IdentityPlaybackMembers(new com.jeeklee.loft.identity.application.service.UserQueries(users));

    @Test
    void theNameIsTheNicknamesNameWithoutTheTag() {
        users.save(onboarded(LUNA, "루나", 427));

        assertThat(members.find(new MemberId(LUNA))).contains(new Member("루나", false));
    }

    @Test
    void theRoleIsTheStoredOne() {
        users.save(onboarded(BOSS, "보스", 1).promoteToAdmin());

        assertThat(members.find(new MemberId(BOSS))).contains(new Member("보스", true));
    }

    @Test
    void anUnknownUserOrOneWithoutANicknameIsNobody() {
        users.save(User.register(new UserId(NEW), new GoogleAccount("sub-new", "new@example.com", true), NOW));

        assertThat(members.find(new MemberId(NEW))).isEmpty();
        assertThat(members.find(new MemberId("00000000-0000-7000-8000-0000000000ff")))
                .isEmpty();
    }

    private static User onboarded(String id, String name, int tag) {
        return User.register(new UserId(id), new GoogleAccount("sub-" + id, id + "@example.com", true), NOW)
                .changeNickname(new Nickname(NicknameName.of(name), NicknameTag.of(tag)));
    }

    /** Just enough of {@link UserRepository} for the adapter (a map by id). */
    private static final class Users implements UserRepository {
        private final Map<UserId, User> byId = new HashMap<>();

        @Override
        public Optional<User> findById(UserId id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<User> findByGoogleSubject(String googleSubject) {
            return byId.values().stream()
                    .filter(u -> u.googleSubject().equals(googleSubject))
                    .findFirst();
        }

        @Override
        public Set<NicknameTag> findTakenTags(String nameKey) {
            return Set.of();
        }

        @Override
        public User save(User user) {
            byId.put(user.id(), user);
            return user;
        }

        @Override
        public void delete(UserId id) {
            byId.remove(id);
        }
    }
}
