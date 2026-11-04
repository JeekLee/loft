package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.MemberName;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioApplication;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * The admin screens' lists ({@code /api/admin/**}): pending applications and every active studio, each with the
 * applicant's or owner's current name and tag ({@link StudioMembers}).
 */
@Service
public class StudioAdminQueries {

    private final StudioQueries queries;
    private final StudioMembers members;

    public StudioAdminQueries(StudioQueries queries, StudioMembers members) {
        this.queries = queries;
        this.members = members;
    }

    /** Pending applications, oldest first. */
    public List<PendingApplication> pendingApplications() {
        List<StudioApplication> pending = queries.pendingApplications();
        Map<MemberId, MemberName> names = members.namesOf(
                pending.stream().map(StudioApplication::applicant).toList());
        return pending.stream()
                .map(application -> new PendingApplication(application, names.get(application.applicant())))
                .toList();
    }

    /** Every active studio, the public ones included, by floor then slot. */
    public List<ActiveStudio> studios() {
        List<StudioView> studios = queries.directory();
        Map<MemberId, MemberName> names = members.namesOf(studios.stream()
                .map(StudioView::ownerId)
                .filter(Objects::nonNull)
                .toList());
        return studios.stream()
                .map(studio -> {
                    MemberId owner = studio.ownerId();
                    return new ActiveStudio(studio, owner == null ? null : names.get(owner));
                })
                .toList();
    }

    /** @param applicant null when the account no longer has a name (deleted) */
    public record PendingApplication(
            StudioApplication application, @Nullable MemberName applicant) {}

    /** @param owner null for a public studio, or when the owner's account no longer has a name */
    public record ActiveStudio(StudioView studio, @Nullable MemberName owner) {}
}
