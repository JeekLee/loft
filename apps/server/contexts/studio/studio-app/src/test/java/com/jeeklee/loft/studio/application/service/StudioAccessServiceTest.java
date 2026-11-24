package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.studio.application.dto.PasswordCheck;
import com.jeeklee.loft.studio.application.dto.PasswordCheck.NotFound;
import com.jeeklee.loft.studio.application.dto.PasswordCheck.NotLocked;
import com.jeeklee.loft.studio.application.dto.PasswordCheck.Ok;
import com.jeeklee.loft.studio.application.dto.PasswordCheck.RateLimited;
import com.jeeklee.loft.studio.application.dto.PasswordCheck.Wrong;
import com.jeeklee.loft.studio.application.port.PasswordHasher;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioPassword;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StudioAccessServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");
    private static final MemberId OWNER = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    private static final MemberId GUEST = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c");
    private static final MemberId OTHER = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5e");
    private static final StudioId LOCKED = new StudioId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5d");
    private static final StudioId OPEN = new StudioId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5f");
    private static final String SECRET = "open-sesame";

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeStudios studios = new FakeStudios();
    private final PlainHasher hasher = new PlainHasher();
    private final StudioAccessService access = new StudioAccessService(
            studios,
            hasher,
            clock,
            org.mockito.Mockito.mock(StudioBanService.class),
            org.mockito.Mockito.mock(StudioRegularsService.class),
            org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.port.StudioMembers.class));

    StudioAccessServiceTest() {
        studios.put(studio(LOCKED, 1).lock("hash:" + SECRET));
        studios.put(studio(OPEN, 2));
    }

    @Test
    void admissionOrderBanBeforeOwnerAndRegularAndAdminStillNeedsPassword() {
        var banned = new java.util.HashMap<MemberId, Instant>();
        var banRepository = new com.jeeklee.loft.studio.application.repository.StudioBanRepository() {
            public Optional<Instant> until(StudioId studio, MemberId member) {
                return Optional.ofNullable(banned.get(member));
            }

            public void upsert(StudioId studio, MemberId member, Instant until) {
                banned.put(member, until);
            }

            public void deleteStudio(StudioId studio) {}

            public void deleteMember(MemberId member) {
                banned.remove(member);
            }
        };
        var regularRepository = new com.jeeklee.loft.studio.application.repository.StudioRegularsRepository() {
            public com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars find(StudioId id) {
                return new com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars(id, Map.of(GUEST, NOW));
            }

            public com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars lock(StudioId id) {
                return find(id);
            }

            public void insert(StudioId studio, MemberId member, Instant at) {}

            public void remove(StudioId studio, MemberId member) {}

            public void deleteStudio(StudioId studio) {}

            public void deleteMember(MemberId member) {}
        };
        var members = new com.jeeklee.loft.studio.application.port.StudioMembers() {
            public Map<MemberId, com.jeeklee.loft.studio.application.dto.MemberName> namesOf(
                    java.util.Collection<MemberId> ids) {
                return ids.contains(GUEST)
                        ? Map.of(GUEST, new com.jeeklee.loft.studio.application.dto.MemberName("손님", "1234"))
                        : Map.of();
            }

            public boolean isAdmin(MemberId member) {
                return member.equals(OTHER);
            }
        };
        var bans = new StudioBanService(banRepository, clock);
        var regulars =
                new StudioRegularsService(regularRepository, new StudioQueries(studios, null, null), members, clock);
        var access = new StudioAccessService(studios, hasher, clock, bans, regulars, members);
        assertThat(access.admit(LOCKED, OWNER, "")).isInstanceOf(PasswordCheck.Privileged.class);
        assertThat(access.admit(LOCKED, GUEST, "")).isInstanceOf(PasswordCheck.Privileged.class);
        bans.ban(LOCKED, OWNER, 10);
        assertThat(access.admit(LOCKED, OWNER, SECRET)).isEqualTo(new PasswordCheck.Banned(10));

        assertThat(bans.ban(LOCKED, GUEST, 10)).isEqualTo(NOW.plusSeconds(600));
        assertThat(access.admit(LOCKED, GUEST, SECRET)).isEqualTo(new PasswordCheck.Banned(10));
        clock.advance(Duration.ofSeconds(1));
        assertThat(access.admit(LOCKED, GUEST, SECRET)).isEqualTo(new PasswordCheck.Banned(10));
        assertThat(bans.ban(LOCKED, GUEST, 30)).isEqualTo(NOW.plusSeconds(1801));
        assertThat(bans.activeUntil(LOCKED, GUEST)).contains(NOW.plusSeconds(1801));
        bans.ban(LOCKED, OTHER, 60);
        assertThat(access.admit(LOCKED, OTHER, "")).isInstanceOf(PasswordCheck.Required.class);
        assertThat(access.admit(LOCKED, OTHER, SECRET)).isInstanceOf(PasswordCheck.Ok.class);
        clock.advance(Duration.ofSeconds(1800));
        assertThat(bans.activeUntil(LOCKED, GUEST)).isEmpty();
        assertThat(access.admit(LOCKED, GUEST, "")).isInstanceOf(PasswordCheck.Privileged.class);
        assertThat(access.admit(OPEN, OTHER, "")).isInstanceOf(PasswordCheck.NotLocked.class);
    }

    @Test
    void theRightPasswordIsOkWithTheCurrentLockVersion() {
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isEqualTo(new Ok(1));
    }

    @Test
    void aWrongPasswordIsWrong() {
        assertThat(access.checkPassword(LOCKED, GUEST, "nope-nope")).isInstanceOf(Wrong.class);
        // A password outside 4-32 characters can never match: wrong as well, and it counts.
        assertThat(access.checkPassword(LOCKED, GUEST, "no")).isInstanceOf(Wrong.class);
    }

    @Test
    void anOpenStudioIsNotLockedAndAnUnknownOneIsNotFound() {
        assertThat(access.checkPassword(OPEN, GUEST, SECRET)).isInstanceOf(NotLocked.class);
        assertThat(access.checkPassword(new StudioId("public-9"), GUEST, SECRET))
                .isInstanceOf(NotFound.class);
        studios.put(studios.byId.get(LOCKED).revoke(NOW));
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isInstanceOf(NotFound.class);
    }

    @Test
    void fiveFailuresInTenMinutesRateLimitEvenTheRightPassword() {
        for (int i = 0; i < StudioAccessService.MAX_FAILURES; i++) {
            clock.advance(Duration.ofMinutes(1));
            assertThat(access.checkPassword(LOCKED, GUEST, "wrong-" + i)).isInstanceOf(Wrong.class);
        }

        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isInstanceOf(RateLimited.class);
        // Per (studio, user): another user is not limited.
        assertThat(access.checkPassword(LOCKED, OTHER, SECRET)).isEqualTo(new Ok(1));
    }

    @Test
    void theLimitLiftsTenMinutesAfterTheOldestFailure() {
        for (int i = 0; i < StudioAccessService.MAX_FAILURES; i++) {
            assertThat(access.checkPassword(LOCKED, GUEST, "wrong-" + i)).isInstanceOf(Wrong.class);
        }
        clock.advance(StudioAccessService.WINDOW.minusSeconds(1));
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isInstanceOf(RateLimited.class);

        clock.advance(Duration.ofSeconds(1));
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isEqualTo(new Ok(1));
    }

    @Test
    void successClearsTheFailures() {
        for (int i = 0; i < StudioAccessService.MAX_FAILURES - 1; i++) {
            access.checkPassword(LOCKED, GUEST, "wrong-" + i);
        }
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isEqualTo(new Ok(1));

        for (int i = 0; i < StudioAccessService.MAX_FAILURES - 1; i++) {
            assertThat(access.checkPassword(LOCKED, GUEST, "wrong-" + i)).isInstanceOf(Wrong.class);
        }
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isEqualTo(new Ok(1));
    }

    @Test
    void aWrongGuessRacingTheRightPasswordStillCounts() {
        // Three failures; the right attempt's own reservation makes four, the racing wrong one five.
        for (int i = 0; i < StudioAccessService.MAX_FAILURES - 2; i++) {
            access.checkPassword(LOCKED, GUEST, "wrong-" + i);
        }
        // While the right password is being compared, a wrong one from the same pair is reserved and fails.
        hasher.duringMatch = () ->
                assertThat(access.checkPassword(LOCKED, GUEST, "racing-wrong")).isInstanceOf(Wrong.class);
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isEqualTo(new Ok(1));
        hasher.duringMatch = () -> {};

        // The success cleared everything up to its own reservation but not the racing failure: four more reach
        // the limit.
        for (int i = 0; i < StudioAccessService.MAX_FAILURES - 1; i++) {
            assertThat(access.checkPassword(LOCKED, GUEST, "wrong-" + i)).isInstanceOf(Wrong.class);
        }
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET)).isInstanceOf(RateLimited.class);
    }

    @Test
    void expiredPairsAreSweptOnceManyAreTracked() {
        for (int i = 0; i <= StudioAccessService.SWEEP_THRESHOLD; i++) {
            access.checkPassword(
                    LOCKED, new MemberId(java.util.UUID.randomUUID().toString()), "wrong");
        }
        assertThat(access.trackedPairs()).isEqualTo(StudioAccessService.SWEEP_THRESHOLD + 1);

        clock.advance(StudioAccessService.WINDOW);
        access.checkPassword(LOCKED, GUEST, "wrong");

        assertThat(access.trackedPairs()).isEqualTo(1);
    }

    @Test
    void aSuccessAloneLeavesNothingTracked() {
        access.checkPassword(LOCKED, GUEST, "wrong");
        access.checkPassword(LOCKED, GUEST, SECRET);
        assertThat(access.trackedPairs()).isZero();
    }

    @Test
    void resultsNeverCarryThePassword() {
        assertThat(access.checkPassword(LOCKED, GUEST, SECRET).toString()).doesNotContain(SECRET);
        assertThat(access.checkPassword(LOCKED, GUEST, "wrong-secret").toString())
                .doesNotContain("wrong-secret");
    }

    private static Studio studio(StudioId id, int slot) {
        return Studio.allocate(id, FloorSlot.of(2, slot), StudioName.of("방 " + slot), StudioIntro.of(""), OWNER, NOW);
    }

    /** "Hashes" by prefixing: enough to tell right from wrong without BCrypt's cost. */
    private static final class PlainHasher implements PasswordHasher {
        Runnable duringMatch = () -> {};

        @Override
        public String hash(StudioPassword password) {
            return "hash:" + password.reveal();
        }

        @Override
        public boolean matches(StudioPassword password, String hash) {
            boolean match = hash.equals(hash(password));
            if (match) {
                Runnable hook = duringMatch;
                duringMatch = () -> {};
                hook.run();
            }
            return match;
        }
    }

    private static final class FakeStudios implements StudioRepository {
        final Map<StudioId, Studio> byId = new HashMap<>();

        void put(Studio studio) {
            byId.put(studio.id(), studio);
        }

        @Override
        public Optional<Studio> findById(StudioId id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<Studio> findActiveByOwner(MemberId owner) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Studio> findActive() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Studio save(Studio studio) {
            throw new UnsupportedOperationException();
        }
    }
}
