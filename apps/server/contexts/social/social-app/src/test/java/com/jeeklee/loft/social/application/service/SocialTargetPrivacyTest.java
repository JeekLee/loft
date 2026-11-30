package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class SocialTargetPrivacyTest {
    static final UserId ME = new UserId(new UUID(0, 1)), TARGET = new UserId(new UUID(0, 2));
    final List<String> calls = new ArrayList<>();
    String scenario = "visible";
    final SocialServiceTest.Memory repo = new SocialServiceTest.Memory();
    final SocialMembers members = new SocialMembers() {
        public Optional<UserId> account(UserId id) {
            throw new UnsupportedOperationException();
        }

        public Map<UserId, Nickname> nicknames(Collection<UserId> ids) {
            throw new UnsupportedOperationException();
        }

        public Optional<Nickname> onboardedNickname(UserId id) {
            throw new UnsupportedOperationException();
        }

        public Optional<Member> find(UserId id) {
            calls.add(id.equals(ME) ? "caller-profile" : "target-profile");
            return id.equals(ME) || !scenario.equals("unknown") ? Optional.of(member(id)) : Optional.empty();
        }

        public Optional<UserId> resolve(@Nullable UserId id, @Nullable String handle) {
            calls.add("resolve-target");
            return scenario.equals("unknown") ? Optional.empty() : Optional.of(TARGET);
        }
    };
    final SocialService social = new SocialService(new SocialTransactions(
            repo,
            repo,
            members,
            new com.jeeklee.loft.social.application.support.InMemoryBlocks() {
                public boolean existsEitherWay(UserId a, UserId b) {
                    calls.add("pairwise-block");
                    assertThat(a).isEqualTo(ME);
                    assertThat(b).isEqualTo(scenario.equals("unknown") ? new UserId(new UUID(0, 0)) : TARGET);
                    Set<List<UserId>> directed = switch (scenario) {
                        case "blocked-by-caller" -> Set.of(List.of(ME, TARGET));
                        case "blocked-by-target" -> Set.of(List.of(TARGET, ME));
                        default -> Set.of();
                    };
                    return directed.contains(List.of(a, b)) || directed.contains(List.of(b, a));
                }
            },
            new FriendStudios() {
                public Optional<Studio> allocated(UserId id) {
                    return Optional.empty();
                }

                public Optional<Studio> find(String id) {
                    return Optional.empty();
                }
            },
            ids -> Map.of(),
            (ids, kind) -> {},
            Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
            event -> {},
            org.mockito.Mockito.mock(com.jeeklee.loft.social.application.port.IntegrationEvents.class)));

    static SocialMembers.Member member(UserId id) {
        return new SocialMembers.Member(
                id.toString(), "name", "0001", new SocialMembers.Avatar("s", "h", "c", "o", "a"));
    }

    void rejected(boolean byHandle) {
        calls.clear();
        assertThatThrownBy(() -> social.send(ME, byHandle ? null : TARGET, byHandle ? "name#0001" : null))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo("SOC-002"));
        assertThat(calls)
                .as("%s selector=%s", scenario, byHandle ? "handle" : "id")
                .containsExactly("caller-profile", "resolve-target", "pairwise-block");
    }

    @Test
    void allPrivacyFailuresUseTheSamePortsAndNeverLoadTargetProfile() {
        privacyCases();
        exhaustBudget(); // SOC-002 failures consumed no permits, for either selector.
    }

    void privacyCases() {
        for (boolean byHandle : List.of(false, true)) {
            for (String state : List.of("unknown", "blocked-by-caller", "blocked-by-target")) {
                scenario = state;
                rejected(byHandle);
            }
        }
    }

    @Test
    void privacyFailuresStillWinAfterCreationBudgetIsExhausted() {
        exhaustBudget();
        privacyCases();
    }

    void exhaustBudget() {
        scenario = "visible";
        for (int i = 0; i < 30; i++) {
            TransactionSynchronizationManager.initSynchronization();
            try {
                social.send(ME, i % 2 == 0 ? TARGET : null, i % 2 == 0 ? null : "name#0001");
                social.cancel(ME, TARGET);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }
        assertThatThrownBy(() -> social.send(ME, TARGET, null))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo("SOC-008"));
    }
}
