package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.studio.application.dto.MemberName;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.application.repository.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class StudioRegularsServiceTest {
    static final MemberId OWNER = new MemberId("00000000-0000-0000-0000-000000000001");
    static final MemberId GUEST = new MemberId("00000000-0000-0000-0000-000000000002");
    static final StudioId ID = new StudioId("regulars-test");
    final Studio studio =
            Studio.allocate(ID, FloorSlot.of(2, 1), StudioName.of("단골"), StudioIntro.of(""), OWNER, Instant.EPOCH);
    final Map<MemberId, MemberName> names =
            new HashMap<>(Map.of(OWNER, new MemberName("주인", "1234"), GUEST, new MemberName("가나다", "5678")));
    final StudioRepository studios = new StudioRepository() {
        public Optional<Studio> findById(StudioId id) {
            return id.equals(ID) ? Optional.of(studio) : Optional.empty();
        }

        public Optional<Studio> findActiveByOwner(MemberId owner) {
            return owner.equals(OWNER) ? Optional.of(studio) : Optional.empty();
        }

        public List<Studio> findActive() {
            return List.of(studio);
        }

        public Studio save(Studio value) {
            throw new UnsupportedOperationException();
        }
    };
    final StudioRegularsRepository repository = new StudioRegularsRepository() {
        StudioRegulars current = new StudioRegulars(ID, Map.of());

        public StudioRegulars find(StudioId id) {
            return current;
        }

        public StudioRegulars lock(StudioId id) {
            return current;
        }

        public void insert(StudioId studio, MemberId member, Instant at) {
            var next = new HashMap<>(current.members());
            next.putIfAbsent(member, at);
            current = new StudioRegulars(studio, next);
        }

        public void remove(StudioId studio, MemberId member) {
            current = current.remove(member);
        }

        public void deleteStudio(StudioId studio) {}

        public void deleteMember(MemberId member) {
            current = current.remove(member);
        }
    };
    final StudioMembers members = new StudioMembers() {
        public Map<MemberId, MemberName> namesOf(Collection<MemberId> ids) {
            var result = new HashMap<MemberId, MemberName>();
            ids.forEach(id -> {
                if (names.containsKey(id)) result.put(id, names.get(id));
            });
            return result;
        }

        public Optional<MemberId> findExactNickname(String name, String tag) {
            return names.entrySet().stream()
                    .filter(e -> e.getValue().name().equals(name)
                            && e.getValue().tag().equals(tag))
                    .map(Map.Entry::getKey)
                    .findFirst();
        }
    };
    final StudioRegularsService service = new StudioRegularsService(
            repository, new StudioQueries(studios, null, null), members, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    @Test
    void ownerOfActiveAllocationOnly() {
        assertThatThrownBy(() -> service.mine(GUEST)).hasMessageContaining("state");
        assertThatThrownBy(() -> service.add(GUEST, null, GUEST.value())).hasMessageContaining("state");
        assertThatThrownBy(() -> service.remove(GUEST, OWNER)).hasMessageContaining("state");
    }

    @Test
    void exactNfcNicknameAndIdempotentAdds() {
        String decomposed = java.text.Normalizer.normalize("가나다", java.text.Normalizer.Form.NFD);
        var first = service.add(OWNER, decomposed + "#5678", null);
        assertThat(first)
                .containsExactly(new StudioRegularsService.Regular(GUEST.value(), "가나다", "5678", Instant.EPOCH));
        assertThat(service.add(OWNER, null, GUEST.value())).isEqualTo(first);
        assertThat(service.isRegular(ID, GUEST)).isTrue();
        assertThatThrownBy(() -> service.add(OWNER, "가나#5678", null)).hasMessageContaining("exact");
        assertThatThrownBy(() -> service.add(OWNER, "가나다#5678", GUEST.value())).hasMessageContaining("exactly one");
        assertThatThrownBy(() -> service.add(OWNER, null, OWNER.value())).hasMessageContaining("owner");
    }

    @Test
    void inertRowsAreExcludedFromTheCapAndPurgedByAddsAndRemoves() {
        for (int n = 0; n < 50; n++)
            repository.insert(ID, new MemberId(String.format("00000000-0000-0001-0000-%012d", n)), Instant.EPOCH);
        assertThat(service.add(OWNER, null, GUEST.value())).hasSize(1);
        assertThat(repository.find(ID).members()).hasSize(1);
        names.remove(GUEST);
        service.remove(OWNER, OWNER);
        assertThat(repository.find(ID).members()).isEmpty();
    }

    @Test
    void deletedAccountsDropFromListsAndCleanupRemovesMembership() {
        service.add(OWNER, null, GUEST.value());
        names.remove(GUEST);
        assertThat(service.isRegular(ID, GUEST)).isFalse();
        assertThat(service.regularsOf(ID)).isEmpty();
        service.deleteMember(GUEST);
        assertThat(service.isRegular(ID, GUEST)).isFalse();
        service.remove(OWNER, GUEST);
        assertThat(service.mine(OWNER)).isEmpty();
    }
}
