package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.dto.MyStudio;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.application.repository.StudioFloorRepository;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only studio views: the world's directory, the floors, a user's own state, the admin lists. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class StudioQueries {

    private StudioView view(Studio studio) {
        return StudioView.of(studio).withAnnouncementsRevision(studioRepository.announcementsRevision(studio.id()));
    }

    private final StudioRepository studioRepository;
    private final StudioApplicationRepository studioApplicationRepository;
    private final StudioFloorRepository studioFloorRepository;

    /** The active studio allocated to this member, if any. */
    public Optional<StudioView> ownedActive(MemberId member) {
        return studioRepository.findActiveByOwner(member).map(this::view);
    }

    /** Every active studio (the two public ones and every allocated one), by floor then slot. */
    public List<StudioView> directory() {
        return studioRepository.findActive().stream().map(this::view).toList();
    }

    /** The active studio {@code id} (public, or allocated and not revoked or returned), empty otherwise. */
    public Optional<StudioView> active(StudioId id) {
        return studioRepository.findById(id).filter(Studio::active).map(this::view);
    }

    /** Recorded studio metadata for moderation history, including ended allocations. */
    public Optional<StudioView> recorded(StudioId id) {
        return studioRepository.findById(id).map(this::view);
    }

    /** The allocation floors (2 and up), lowest first. Floor 1 is static and not listed. */
    public List<FloorNumber> floors() {
        return studioFloorRepository.findAll();
    }

    /** {@code member}'s active studio or pending application. */
    public MyStudio mine(MemberId member) {
        return new MyStudio(
                studioRepository.findActiveByOwner(member).map(this::view).orElse(null),
                studioApplicationRepository.findPendingByApplicant(member).orElse(null));
    }

    /** Pending applications, oldest first (the admin's queue). */
    public List<StudioApplication> pendingApplications() {
        return studioApplicationRepository.findPending();
    }

    /** Active allocated studios (not the public ones), by floor then slot. */
    public List<StudioView> allocated() {
        return studioRepository.findActive().stream()
                .filter(studio -> studio.kind() == StudioKind.ALLOCATED)
                .map(this::view)
                .toList();
    }
}
