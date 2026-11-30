package com.jeeklee.loft.studio.infrastructure.external.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.studio.application.dto.MemberName;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Names come from identity's current nickname in one batched read; deleted accounts (and, unreachable for studio
 * members, accounts without a nickname) are left out, and repeated ids are asked for once.
 */
class IdentityStudioMembersTest {

    private static final Instant NOW = Instant.parse("2026-11-05T09:00:00Z");
    private static final String LUNA = "0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a01";
    private static final String SOL = "0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a02";
    private static final String NO_NICKNAME = "0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a03";
    private static final String GONE = "0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a04";

    private final FakeUsers users = new FakeUsers();
    private final IdentityStudioMembers members =
            new IdentityStudioMembers(new com.jeeklee.loft.identity.api.internal.MemberDirectoryAdapter(
                    new com.jeeklee.loft.identity.application.service.UserQueries(users),
                    mock(com.jeeklee.loft.identity.application.service.AvatarService.class),
                    mock(com.jeeklee.loft.identity.application.dao.UserLookupDao.class)));

    @Test
    void returnsTheCurrentNicknameOfEveryExistingMemberInOneBatchedRead() {
        users.add(named(LUNA, "루나", 427));
        users.add(named(SOL, "솔라", 1));
        users.add(User.register(new UserId(NO_NICKNAME), account(NO_NICKNAME), NOW));

        Map<MemberId, MemberName> names = members.namesOf(List.of(
                new MemberId(LUNA),
                new MemberId(GONE),
                new MemberId(SOL),
                new MemberId(LUNA),
                new MemberId(NO_NICKNAME)));

        assertThat(names)
                .containsOnly(
                        Map.entry(new MemberId(LUNA), new MemberName("루나", "0427")),
                        Map.entry(new MemberId(SOL), new MemberName("솔라", "0001")));
        assertThat(users.batches).hasSize(1);
        assertThat(users.singleReads).isZero();
        assertThat(users.batches.get(0))
                .containsExactly(new UserId(LUNA), new UserId(GONE), new UserId(SOL), new UserId(NO_NICKNAME));
    }

    @Test
    void anEmptyListReadsNothing() {
        assertThat(members.namesOf(List.of())).isEmpty();
        assertThat(users.batches).isEmpty();
    }

    @Test
    void eventAuthorizationRequiresOnboardingWhileExistenceStillIncludesUnfinishedAccounts() {
        var member = new MemberId(NO_NICKNAME);
        users.add(User.register(new UserId(NO_NICKNAME), account(NO_NICKNAME), NOW));
        assertThat(members.exists(member)).isTrue();
        assertThat(members.onboarded(member)).isFalse();
        assertThat(members.exists(new MemberId(GONE))).isFalse();
        assertThat(members.onboarded(new MemberId(GONE))).isFalse();
    }

    private static User named(String id, String name, int tag) {
        return User.register(new UserId(id), account(id), NOW)
                .changeNickname(new Nickname(NicknameName.of(name), NicknameTag.of(tag)));
    }

    private static GoogleAccount account(String id) {
        return new GoogleAccount("sub-" + id, id + "@example.com", true);
    }

    /** Holds users in memory and records each batched read; single reads are not expected. */
    private static final class FakeUsers implements UserRepository {

        private final Map<UserId, User> byId = new HashMap<>();
        final List<List<UserId>> batches = new ArrayList<>();
        int singleReads;

        void add(User user) {
            byId.put(user.id(), user);
        }

        @Override
        public List<User> findAllById(Collection<UserId> ids) {
            batches.add(List.copyOf(ids));
            return ids.stream().distinct().map(byId::get).filter(u -> u != null).toList();
        }

        @Override
        public Optional<User> findById(UserId id) {
            singleReads++;
            return Optional.ofNullable(byId.get(id));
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
