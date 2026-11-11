package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.application.repository.StudioFloorRepository;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.FloorNumber;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioApplication;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioKind;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only studio views: the world's directory, the floors, a user's own state, the admin lists. */
@Service
@Transactional(readOnly = true)
public class StudioQueries {

    private final StudioDesigns designs;
    private final StudioAnnouncements announcements;

    private StudioView view(Studio studio) {
        return designs.view(studio)
                .withAnnouncementsRevision(announcements.enabled() ? studios.announcementsRevision(studio.id()) : 0);
    }

    private final StudioRepository studios;
    private final StudioApplicationRepository applications;
    private final StudioFloorRepository floors;

    public StudioQueries(
            StudioRepository studios, StudioApplicationRepository applications, StudioFloorRepository floors) {
        this(studios, applications, floors, new StudioDesigns(false));
    }

    public StudioQueries(
            StudioRepository studios,
            StudioApplicationRepository applications,
            StudioFloorRepository floors,
            StudioDesigns designs) {
        this(studios, applications, floors, designs, new StudioAnnouncements(false));
    }

    @org.springframework.beans.factory.annotation.Autowired
    public StudioQueries(
            StudioRepository studios,
            StudioApplicationRepository applications,
            StudioFloorRepository floors,
            StudioDesigns designs,
            StudioAnnouncements announcements) {
        this.announcements = announcements;
        this.designs = designs;
        this.studios = studios;
        this.applications = applications;
        this.floors = floors;
    }

    /** The active studio allocated to this member, if any. */
    public Optional<StudioView> ownedActive(MemberId member) {
        return studios.findActiveByOwner(member).map(this::view);
    }

    /** Every active studio (the two public ones and every allocated one), by floor then slot. */
    public List<StudioView> directory() {
        return studios.findActive().stream().map(this::view).toList();
    }

    /** The active studio {@code id} (public, or allocated and not revoked or returned), empty otherwise. */
    public Optional<StudioView> active(StudioId id) {
        return studios.findById(id).filter(Studio::active).map(this::view);
    }

    /** Recorded studio metadata for moderation history, including ended allocations. */
    public Optional<StudioView> recorded(StudioId id) {
        return studios.findById(id).map(this::view);
    }

    /** The allocation floors (2 and up), lowest first. Floor 1 is static and not listed. */
    public List<FloorNumber> floors() {
        return floors.findAll();
    }

    /** {@code member}'s active studio or pending application. */
    public MyStudio mine(MemberId member) {
        return new MyStudio(
                studios.findActiveByOwner(member).map(this::view).orElse(null),
                applications.findPendingByApplicant(member).orElse(null));
    }

    /** Pending applications, oldest first (the admin's queue). */
    public List<StudioApplication> pendingApplications() {
        return applications.findPending();
    }

    /** Active allocated studios (not the public ones), by floor then slot. */
    public List<StudioView> allocated() {
        return studios.findActive().stream()
                .filter(studio -> studio.kind() == StudioKind.ALLOCATED)
                .map(this::view)
                .toList();
    }
}
