package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.application.port.PasswordHasher;
import com.jeeklee.loft.studio.application.repository.StudioApplicationRepository;
import com.jeeklee.loft.studio.application.repository.StudioFloorRepository;
import com.jeeklee.loft.studio.application.repository.StudioNoticeRepository;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.FloorNumber;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeKind;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioApplication;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import com.jeeklee.loft.studio.domain.model.StudioPassword;
import com.jeeklee.loft.studio.domain.service.SlotAllocator;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The allocation lifecycle: approve (allocate the lowest free slot, adding a floor when all are full), reject,
 * revoke, and the owner's return, rename, lock and unlock. Every method is one transaction (lock hashes before
 * its transaction starts); its events are
 * published inside it and reach {@code @TransactionalEventListener(AFTER_COMMIT)} listeners only on commit
 * (ADR-0003).
 */
@Service
public class StudioAllocationService {

    private final StudioRepository studios;
    private final StudioAnnouncementService announcements;
    private final StudioDoorService doors;
    private final StudioApplicationRepository applications;
    private final StudioFloorRepository floors;
    private final StudioNoticeRepository notices;
    private final PasswordHasher hasher;
    private final StudioIdGenerator ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public StudioAllocationService(
            StudioRepository studios,
            StudioAnnouncementService announcements,
            StudioDoorService doors,
            StudioApplicationRepository applications,
            StudioFloorRepository floors,
            StudioNoticeRepository notices,
            PasswordHasher hasher,
            StudioIdGenerator ids,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.studios = studios;
        this.announcements = announcements;
        this.doors = doors;
        this.applications = applications;
        this.floors = floors;
        this.notices = notices;
        this.hasher = hasher;
        this.ids = ids;
        this.events = events;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Approves a pending application: allocates the lowest free slot of the lowest floor (a new floor when every
     * slot is taken), stores the studio and an APPROVED notice, and publishes {@link StudioApplicationApproved},
     * then {@link FloorAdded} if a floor was added, then {@link StudioAllocated}. Concurrent approvals are
     * serialized by the allocation lock ({@link StudioFloorRepository#lockForAllocation()}).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code COM-404} for an unknown application,
     *     {@code STU-013} when it is not pending. (An applicant who already owns an active studio cannot reach
     *     here, since submitting is refused then; if it happened anyway, the owner index would refuse the save
     *     with {@code STU-008}.)
     */
    @Transactional
    public AllocatedStudio approve(ApplicationId applicationId, MemberId admin) {
        // Lock first: everything read below is then current, including another approval that just committed.
        List<FloorNumber> allFloors = floors.lockForAllocation();
        StudioApplication application = applications
                .findById(applicationId)
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        StudioId studioId = ids.nextStudioId();
        StudioApplication approved = application.approve(admin, studioId, now);

        Set<FloorSlot> taken = studios.findActive().stream()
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
            floors.add(next, now);
            added = Optional.of(next);
            location = SlotAllocator.lowestFree(List.of(next), Set.of()).orElseThrow();
        }

        Studio studio = studios.save(Studio.allocate(
                studioId, location, application.name(), application.intro(), application.applicant(), now));
        applications.save(approved);
        StudioNotice notice = notices.save(StudioNotice.create(
                ids.nextNoticeId(), application.applicant(), NoticeKind.APPROVED, studio.name(), null, location, now));

        events.publishEvent(new StudioApplicationApproved(
                applicationId, application.applicant(), studioId, location, studio.name(), notice.id()));
        added.ifPresent(floor -> events.publishEvent(new FloorAdded(floor)));
        events.publishEvent(new StudioAllocated(studioId, application.applicant(), location, studio.name()));
        return new AllocatedStudio(studioId, location);
    }

    /**
     * Rejects a pending application with a reason; stores a REJECTED notice and publishes
     * {@link StudioApplicationRejected}.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-014} for a bad reason, {@code COM-404}
     *     for an unknown application, {@code STU-013} when it is not pending
     */
    @Transactional
    public void reject(ApplicationId applicationId, MemberId admin, String rawReason) {
        Reason reason = Reason.of(rawReason);
        StudioApplication application = applications
                .findById(applicationId)
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        applications.save(application.reject(admin, reason, now));
        StudioNotice notice = notices.save(StudioNotice.create(
                ids.nextNoticeId(),
                application.applicant(),
                NoticeKind.REJECTED,
                application.name(),
                reason,
                null,
                now));
        events.publishEvent(new StudioApplicationRejected(
                applicationId, application.applicant(), application.name(), reason, notice.id()));
    }

    /**
     * An admin takes an active allocated studio back: it ends, its lock is cleared and its slot is free for the
     * next approval. Stores a REVOKED notice for the owner and publishes {@link StudioRevoked}.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code STU-014} for a bad reason, {@code COM-404}
     *     for an unknown studio, {@code STU-013} for a public or already ended studio
     */
    @Transactional
    public void revoke(StudioId studioId, MemberId admin, String rawReason) {
        Reason reason = Reason.of(rawReason);
        Studio studio =
                studios.lockById(studioId).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        Studio ended = studio.revoke(now);
        doors.cleanup(studioId);
        announcements.clearForLifecycle(studioId);
        Studio revoked = studios.save(ended);
        MemberId owner = Objects.requireNonNull(revoked.owner(), "allocated studio without owner");
        StudioNotice notice = notices.save(StudioNotice.create(
                ids.nextNoticeId(), owner, NoticeKind.REVOKED, revoked.name(), reason, revoked.location(), now));
        events.publishEvent(
                new StudioRevoked(studioId, owner, revoked.location(), revoked.name(), reason, notice.id()));
    }

    /**
     * The owner gives their studio back: it ends, its lock is cleared and its slot is free. Publishes
     * {@link StudioReturned}.
     *
     * @throws com.jeeklee.loft.shared.exception.ForbiddenException {@code STU-012} when the user owns no studio
     */
    @Transactional
    public void returnStudio(MemberId owner) {
        Studio studio = studios.lockById(owned(owner).id())
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
        Studio ended = studio.returnStudio(clock.instant());
        doors.cleanup(studio.id());
        announcements.clearForLifecycle(studio.id());
        Studio returned = studios.save(ended);
        events.publishEvent(new StudioReturned(returned.id(), owner, returned.location(), returned.name()));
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
        Studio renamed = studios.save(studio.rename(name));
        events.publishEvent(new StudioRenamed(renamed.id(), renamed.location(), studio.name(), name));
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
        String hash = hasher.hash(password);
        transaction.executeWithoutResult(status -> {
            Studio locked = studios.save(owned(owner).lock(hash));
            events.publishEvent(new StudioLockChanged(locked.id(), true, locked.lockVersion()));
        });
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
        Studio open = studios.save(studio.unlock());
        events.publishEvent(new StudioLockChanged(open.id(), false, open.lockVersion()));
    }

    private Studio owned(MemberId owner) {
        return studios.findActiveByOwner(owner)
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
    }
}
