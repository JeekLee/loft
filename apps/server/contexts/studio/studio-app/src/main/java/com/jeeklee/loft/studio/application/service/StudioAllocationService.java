package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.dto.AllocatedStudio;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.application.port.PasswordHasher;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.application.repository.StudioFloorRepository;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioPassword;
import com.jeeklee.loft.studio.domain.service.SlotAllocator;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The allocation lifecycle: approve (allocate the lowest free slot, adding a floor when all are full), reject,
 * revoke, and the owner's return, rename, lock and unlock. Every method is one transaction (lock hashes before
 * its transaction starts); its events are
 * published inside it and reach {@code @TransactionalEventListener(AFTER_COMMIT)} listeners only on commit
 * (ADR-0003).
 */
@Service
@RequiredArgsConstructor
public class StudioAllocationService {

    private final StudioRepository studioRepository;
    private final StudioAnnouncementService studioAnnouncementService;
    private final StudioDoorService studioDoorService;
    private final StudioRegularsService studioRegularsService;
    private final StudioBanService studioBanService;
    private final StudioApplicationRepository studioApplicationRepository;
    private final StudioFloorRepository studioFloorRepository;
    private final PasswordHasher passwordHasher;
    private final StudioMembers studioMembers;
    private final StudioIdGenerator studioIdGenerator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final com.jeeklee.loft.studio.application.port.IntegrationEvents integrationEvents;
    private final Clock clock;
    private final StudioAllocationTransactions studioAllocationTransactions;

    /**
     * Approves a pending application: allocates the lowest free slot of the lowest floor (a new floor when every
     * slot is taken), stores the studio, and publishes {@link StudioApplicationApproved},
     * then {@link FloorAdded} if a floor was added, then {@link StudioAllocated}. Concurrent approvals are
     * serialized by the allocation lock ({@link StudioFloorRepository#lockForAllocation()}).
     *
     * <p>The applicant must still exist, checked under the allocation lock. An account deletion that commits while
     * this approval is in flight is serialized by the same lock ({@link #returnStudioOfDeletedAccount}).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code COM-404} for an unknown application,
     *     {@code STU-013} when it is not pending, {@code STU-040} when the applicant's account no longer exists
     *     (the account-deletion cleanup deletes such applications; this guards a missed or late cleanup). (An
     *     applicant who already owns an active studio cannot reach here, since submitting is refused then; if it
     *     happened anyway, the owner index would refuse the save with {@code STU-008}.)
     */
    @Transactional
    public AllocatedStudio approve(ApplicationId applicationId, MemberId admin) {
        // Lock first: everything read below is then current, including another approval that just committed.
        List<FloorNumber> allFloors = studioFloorRepository.lockForAllocation();
        StudioApplication application = studioApplicationRepository
                .findById(applicationId)
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        if (!studioMembers.exists(application.applicant())) {
            throw ExceptionCreator.create(StudioErrorCode.APPLICANT_DELETED);
        }
        Instant now = clock.instant();
        StudioId studioId = studioIdGenerator.nextStudioId();
        StudioApplication approved = application.approve(admin, studioId, now);

        Set<FloorSlot> taken = studioRepository.findActive().stream()
                .map(Studio::location)
                .filter(location -> location.floor().allocatable())
                .collect(Collectors.toSet());
        Optional<FloorSlot> free = SlotAllocator.lowestFree(allFloors, taken);
        Optional<FloorNumber> added = Optional.empty();
        FloorSlot location;
        if (free.isPresent()) {
            location = free.get();
        } else {
            FloorNumber next = SlotAllocator.nextFloor(allFloors);
            studioFloorRepository.add(next, now);
            added = Optional.of(next);
            location = SlotAllocator.lowestFree(List.of(next), Set.of()).orElseThrow();
        }

        Studio studio = studioRepository.save(Studio.allocate(
                studioId, location, application.name(), application.intro(), application.applicant(), now));
        studioApplicationRepository.save(approved);

        {
            var fact = new StudioApplicationApproved(
                    applicationId, application.applicant(), studioId, location, studio.name());
            integrationEvents.publish(fact);
            applicationEventPublisher.publishEvent(fact);
        }
        added.ifPresent(floor -> applicationEventPublisher.publishEvent(new FloorAdded(floor)));
        applicationEventPublisher.publishEvent(
                new StudioAllocated(studioId, application.applicant(), location, studio.name()));
        return new AllocatedStudio(studioId, location);
    }

    /**
     * Rejects a pending application with a reason; publishes
     * {@link StudioApplicationRejected}.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-014} for a bad reason, {@code COM-404}
     *     for an unknown application, {@code STU-013} when it is not pending
     */
    @Transactional
    public void reject(ApplicationId applicationId, MemberId admin, String rawReason) {
        Reason reason = Reason.of(rawReason);
        StudioApplication application = studioApplicationRepository
                .findById(applicationId)
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        studioApplicationRepository.save(application.reject(admin, reason, now));
        {
            var fact =
                    new StudioApplicationRejected(applicationId, application.applicant(), application.name(), reason);
            integrationEvents.publish(fact);
            applicationEventPublisher.publishEvent(fact);
        }
    }

    /**
     * An admin takes an active allocated studio back: it ends, its lock is cleared and its slot is free for the
     * next approval. Publishes {@link StudioRevoked}.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-014} for a bad reason, {@code COM-404}
     *     for an unknown studio, {@code STU-013} for a public or already ended studio
     */
    @Transactional
    public void revoke(StudioId studioId, MemberId admin, String rawReason) {
        Reason reason = Reason.of(rawReason);
        Studio studio = studioRepository
                .lockById(studioId)
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        Studio ended = studio.revoke(now);
        clearEnded(studioId);
        Studio revoked = studioRepository.save(ended);
        MemberId owner = Objects.requireNonNull(revoked.owner(), "allocated studio without owner");
        {
            var fact = new StudioRevoked(studioId, owner, revoked.location(), revoked.name(), reason);
            integrationEvents.publish(fact);
            applicationEventPublisher.publishEvent(fact);
        }
    }

    /**
     * The owner gives their studio back: it ends, its lock is cleared and its slot is free. Publishes
     * {@link StudioReturned}.
     *
     * @throws com.jeeklee.loft.shared.exception.ForbiddenException {@code STU-012} when the user owns no studio
     */
    @Transactional
    public void returnStudio(MemberId owner) {
        returnOwned(owner, owned(owner).id());
    }

    /**
     * Returns the active studio of a deleted account, if any, inside the deleting transaction (TD-015). Takes the
     * allocation lock <em>before</em> looking for the studio, so it serializes with an in-flight {@link #approve}
     * of the same account: if the approval holds the lock, this waits for it to commit and then sees (and returns)
     * the new studio; if this holds it, the approval waits and then fails its existence check ({@code STU-040}).
     * Lock order here is user row (the delete) → allocation lock → studio row; {@link #approve} takes the
     * allocation lock and never a user row (it only reads users, and nothing it writes has a foreign key to them),
     * so the two cannot deadlock. This is the only studio cleanup in the deleting transaction: the door photo goes with
     * the return ({@link #clearEnded}), not from a listener of its own that could race a revoke.
     */
    @Transactional
    public void returnStudioOfDeletedAccount(MemberId owner) {
        studioFloorRepository.lockForAllocation();
        studioRepository
                .findActiveByOwner(owner)
                .flatMap(found -> studioRepository.lockById(found.id()))
                // A revoke of the same studio may have committed while the row lock waited: it is already ended,
                // nothing is left to return, and the account deletion goes on (final review F4).
                .filter(Studio::active)
                .ifPresent(studio -> returnLocked(owner, studio));
    }

    private void returnOwned(MemberId owner, StudioId studioId) {
        returnLocked(
                owner,
                studioRepository
                        .lockById(studioId)
                        .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND)));
    }

    private void returnLocked(MemberId owner, Studio studio) {
        Studio ended = studio.returnStudio(clock.instant());
        clearEnded(studio.id());
        Studio returned = studioRepository.save(ended);
        applicationEventPublisher.publishEvent(
                new StudioReturned(returned.id(), owner, returned.location(), returned.name()));
    }

    /**
     * What ends with a studio, in the ending transaction under its row lock: door photo, announcements, regulars and
     * bans. Called here and not from a {@code BEFORE_COMMIT} listener of {@link StudioReturned}: the account-deletion
     * return publishes that event from inside a {@code BEFORE_COMMIT} listener, and a listener registered then never
     * gets its own {@code beforeCommit} (Spring iterates a snapshot), so the regulars and bans stayed.
     */
    private void clearEnded(StudioId studioId) {
        studioDoorService.cleanup(studioId);
        studioAnnouncementService.clearForLifecycle(studioId);
        studioRegularsService.deleteStudio(studioId);
        studioBanService.deleteStudio(studioId);
    }

    /**
     * Renames the owner's studio; publishes {@link StudioRenamed} when the name changed.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-009} for a bad name, {@code STU-012}
     *     when the user owns no studio
     */
    @Transactional
    public StudioView rename(MemberId owner, String rawName) {
        StudioName name = StudioName.of(rawName);
        Studio studio = owned(owner);
        if (studio.name().equals(name)) {
            return StudioView.of(studio);
        }
        Studio renamed = studioRepository.save(studio.rename(name));
        applicationEventPublisher.publishEvent(
                new StudioRenamed(renamed.id(), renamed.location(), studio.name(), name));
        return StudioView.of(renamed);
    }

    /**
     * Locks the owner's studio with {@code rawPassword}, or changes the password of a locked one (stored as a hash
     * only). Publishes {@link StudioLockChanged} with the new lock version. Not one {@code @Transactional} method on
     * purpose: the hash is computed before its transaction starts.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-011} for a bad password,
     *     {@code STU-012} when the user owns no studio
     */
    public void lock(MemberId owner, String rawPassword) {
        StudioPassword password = StudioPassword.of(rawPassword);
        // Cheap ownership check first, then BCrypt (~80 ms) outside any transaction: no connection or row is held
        // while hashing. The transaction below loads the studio again, so a revoke in between still wins.
        owned(owner);
        String hash = passwordHasher.hash(password);
        studioAllocationTransactions.lock(owner, hash);
    }

    /**
     * Opens the owner's studio; publishes {@link StudioLockChanged} if it was locked. Unlocking an open studio
     * does nothing.
     *
     * @throws com.jeeklee.loft.shared.exception.ForbiddenException {@code STU-012} when the user owns no studio
     */
    @Transactional
    public void unlock(MemberId owner) {
        Studio studio = owned(owner);
        if (!studio.locked()) {
            return;
        }
        Studio open = studioRepository.save(studio.unlock());
        applicationEventPublisher.publishEvent(new StudioLockChanged(open.id(), false, open.lockVersion()));
    }

    private Studio owned(MemberId owner) {
        return studioRepository
                .findActiveByOwner(owner)
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
    }
}
