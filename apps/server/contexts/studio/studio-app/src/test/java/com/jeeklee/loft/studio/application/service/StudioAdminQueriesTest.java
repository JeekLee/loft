package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.studio.application.port.MemberName;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.application.repository.StudioFloorRepository;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries.ActiveStudio;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries.PendingApplication;
import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The admin lists join applications and studios with the members' current names by {@link MemberId} value; a member
 * the port no longer knows (deleted account, ruling R23) gets a null name instead of failing the list.
 */
class StudioAdminQueriesTest {

    private static final Instant NOW = Instant.parse("2026-11-05T09:00:00Z");
    private static final MemberId LUNA = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a01");
    private static final MemberId GONE = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a02");

    private final List<Studio> studios = new ArrayList<>();
    private final List<StudioApplication> applications = new ArrayList<>();
    private final RecordingMembers members = new RecordingMembers(Map.of(LUNA, new MemberName("루나", "0427")));
    private final StudioAdminQueries queries = new StudioAdminQueries(
            new StudioQueries(studioRepository(), applicationRepository(), floors()),
            members,
            org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository.class),
            java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));

    @Test
    void pendingApplicationsCarryTheApplicantsNameOrNullWhenTheAccountIsGone() {
        applications.add(application("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4b01", LUNA, "루나의 방"));
        applications.add(application("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4b02", GONE, "남은 신청"));

        List<PendingApplication> pending = queries.pendingApplications();

        assertThat(pending)
                .extracting(p -> p.application().name().value(), PendingApplication::applicant)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("루나의 방", new MemberName("루나", "0427")),
                        org.assertj.core.groups.Tuple.tuple("남은 신청", null));
        // Looked up with equal (not identical) ids, once for the whole list.
        assertThat(members.calls).containsExactly(List.of(LUNA, GONE));
    }

    @Test
    void studiosCarryTheOwnersNameNullForPublicStudiosAndDeletedOwners() {
        studios.add(publicStudio(1));
        studios.add(Studio.allocate(
                new StudioId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4c01"),
                FloorSlot.of(2, 1),
                StudioName.of("루나의 방"),
                StudioIntro.of(""),
                new MemberId(LUNA.value()),
                NOW));
        studios.add(Studio.allocate(
                new StudioId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4c02"),
                FloorSlot.of(2, 2),
                StudioName.of("빈 방"),
                StudioIntro.of(""),
                GONE,
                NOW));

        List<ActiveStudio> active = queries.studios();

        assertThat(active)
                .extracting(a -> a.studio().name().value(), ActiveStudio::owner)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("공개 작업실 1", null),
                        org.assertj.core.groups.Tuple.tuple("루나의 방", new MemberName("루나", "0427")),
                        org.assertj.core.groups.Tuple.tuple("빈 방", null));
        assertThat(members.calls).containsExactly(List.of(LUNA, GONE)); // public studios have no owner to look up
    }

    @Test
    void emptyListsNeedNoLookup() {
        assertThat(queries.pendingApplications()).isEmpty();
        assertThat(queries.studios()).isEmpty();
        assertThat(members.calls).containsExactly(List.of(), List.of());
    }

    private static StudioApplication application(String id, MemberId applicant, String name) {
        return StudioApplication.submit(new ApplicationId(id), applicant, StudioName.of(name), StudioIntro.of(""), NOW);
    }

    private static Studio publicStudio(int n) {
        return Studio.restore(
                StudioId.publicStudio(n),
                StudioKind.PUBLIC,
                FloorSlot.of(1, n),
                StudioName.of("공개 작업실 " + n),
                StudioIntro.of(""),
                null,
                null,
                0,
                StudioStatus.ALLOCATED,
                NOW,
                null,
                0);
    }

    private StudioRepository studioRepository() {
        return new StudioRepository() {
            @Override
            public Optional<Studio> findById(StudioId id) {
                return studios.stream().filter(s -> s.id().equals(id)).findFirst();
            }

            @Override
            public Optional<Studio> findActiveByOwner(MemberId owner) {
                return studios.stream().filter(s -> owner.equals(s.owner())).findFirst();
            }

            @Override
            public List<Studio> findActive() {
                return List.copyOf(studios);
            }

            @Override
            public Studio save(Studio studio) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private StudioApplicationRepository applicationRepository() {
        return new StudioApplicationRepository() {
            @Override
            public Optional<StudioApplication> findById(ApplicationId id) {
                return applications.stream().filter(a -> a.id().equals(id)).findFirst();
            }

            @Override
            public Optional<StudioApplication> findPendingByApplicant(MemberId applicant) {
                return applications.stream()
                        .filter(a -> a.applicant().equals(applicant))
                        .findFirst();
            }

            @Override
            public List<StudioApplication> findPending() {
                return List.copyOf(applications);
            }

            @Override
            public int deletePendingByApplicant(MemberId applicant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public StudioApplication save(StudioApplication application) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static StudioFloorRepository floors() {
        return new StudioFloorRepository() {
            @Override
            public List<FloorNumber> lockForAllocation() {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<FloorNumber> findAll() {
                return List.of(new FloorNumber(2));
            }

            @Override
            public void add(FloorNumber floor, Instant now) {
                throw new UnsupportedOperationException();
            }
        };
    }

    /** Knows a fixed set of names and records every lookup (as a list of the ids asked for). */
    private static final class RecordingMembers implements StudioMembers {

        private final Map<MemberId, MemberName> known;
        final List<List<MemberId>> calls = new ArrayList<>();

        RecordingMembers(Map<MemberId, MemberName> known) {
            this.known = known;
        }

        @Override
        public Map<MemberId, MemberName> namesOf(Collection<MemberId> members) {
            calls.add(List.copyOf(members));
            Map<MemberId, MemberName> found = new HashMap<>();
            for (MemberId member : members) {
                MemberName name = known.get(new MemberId(member.value()));
                if (name != null) {
                    found.put(member, name);
                }
            }
            return found;
        }
    }
}
