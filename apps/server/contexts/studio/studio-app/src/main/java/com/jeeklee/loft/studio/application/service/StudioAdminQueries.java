package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.dto.MemberName;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * The admin screens' lists ({@code /api/admin/**}): pending applications and every active studio, each with the
 * applicant's or owner's current name and tag ({@link StudioMembers}).
 */
@Service
@RequiredArgsConstructor
public class StudioAdminQueries {
    public List<PendingApplicationData> pendingApplicationData() {
        return pendingApplications().stream().map(PendingApplicationData::of).toList();
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<ActiveStudioData> studioData() {
        return studios().stream().map(ActiveStudioData::of).toList();
    }

    private final StudioQueries studioQueries;
    private final StudioMembers studioMembers;
    private final com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository
            studioAnnouncementRepository;
    private final java.time.Clock clock;

    /** Pending applications, oldest first. */
    public List<PendingApplication> pendingApplications() {
        List<StudioApplication> pending = studioQueries.pendingApplications();
        Map<MemberId, MemberName> names = studioMembers.namesOf(
                pending.stream().map(StudioApplication::applicant).toList());
        return pending.stream()
                .map(application -> new PendingApplication(application, names.get(application.applicant())))
                .toList();
    }

    /** Every active studio, the public ones included, by floor then slot. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<ActiveStudio> studios() {
        List<StudioView> studios = studioQueries.directory();
        var now = clock.instant();
        Map<MemberId, MemberName> names = studioMembers.namesOf(studios.stream()
                .map(StudioView::ownerId)
                .filter(Objects::nonNull)
                .toList());
        return studios.stream()
                .map(studio -> {
                    MemberId owner = studio.ownerId();
                    long count = studioAnnouncementRepository.findByStudio(studio.studioId()).stream()
                            .filter(a -> a.state(now)
                                    != com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement.State.ENDED)
                            .count();
                    return new ActiveStudio(studio, owner == null ? null : names.get(owner), count);
                })
                .toList();
    }

    /** @param applicant null when the account no longer has a name (deleted) */
    public record PendingApplication(
            StudioApplication application, @Nullable MemberName applicant) {}

    /** @param owner null for a public studio, or when the owner's account no longer has a name */
    public record ActiveStudio(StudioView studio, @Nullable MemberName owner, long announcementCount) {
        public ActiveStudio(StudioView studio, @Nullable MemberName owner) {
            this(studio, owner, 0);
        }
    }
}
