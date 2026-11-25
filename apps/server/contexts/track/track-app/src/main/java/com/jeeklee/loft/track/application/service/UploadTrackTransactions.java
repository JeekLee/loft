package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.lock.AdvisoryLock;
import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.track.application.event.UploadTrackDeleted;
import com.jeeklee.loft.track.application.port.TrackWriteJournal;
import com.jeeklee.loft.track.application.repository.TrackRepository;
import com.jeeklee.loft.track.domain.exception.TrackErrorCode;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.Cover;
import com.jeeklee.loft.track.domain.model.track.StorageQuota;
import com.jeeklee.loft.track.domain.model.track.TrackId;
import com.jeeklee.loft.track.domain.model.track.TrackTitle;
import com.jeeklee.loft.track.domain.model.track.UploadTrack;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Short upload database steps; called through the injected proxy by TrackService. */
@Service
@RequiredArgsConstructor
public class UploadTrackTransactions {
    private final TrackRepository trackRepository;
    private final TrackWriteJournal trackWriteJournal;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public void upload(MemberId owner, UploadTrack upload, List<String> journaled) {
        StorageQuota.requireRoom(trackRepository.usedBytes(owner), upload.storedBytes());
        trackRepository.add(upload);
        claim(journaled);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public UploadTrack update(MemberId owner, TrackId id, @Nullable TrackTitle title) {
        UploadTrack upload = owned(owner, id);
        if (title != null) {
            upload = upload.rename(title);
        }
        trackRepository.update(upload);
        return upload;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public UploadTrack replaceCover(
            MemberId owner, TrackId id, Cover cover, List<String> released, List<String> journaled) {
        UploadTrack fresh = owned(owner, id);
        UploadTrack changed = fresh.replaceCover(cover);
        StorageQuota.requireRoom(trackRepository.usedBytes(owner), changed.storedBytes() - fresh.storedBytes());
        trackRepository.update(changed);
        fresh.coverKey().ifPresent(released::add);
        trackRepository.queueObjectRemoval(released);
        claim(journaled);
        return changed;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public void delete(MemberId owner, TrackId id, List<String> released) {
        released.addAll(remove(owned(owner, id)));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public int deleteAllOf(MemberId owner, List<String> released) {
        List<UploadTrack> all = trackRepository.byOwner(owner);
        all.forEach(upload -> released.addAll(remove(upload)));
        return all.size();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(List<String> keys) {
        keys.forEach(key -> trackWriteJournal.record(key, clock.instant()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void discard(List<String> left, List<String> journaled) {
        if (!left.isEmpty()) {
            trackRepository.queueObjectRemoval(left);
        }
        journaled.forEach(trackWriteJournal::remove);
    }

    /** Removes the row, queues its objects and publishes {@link UploadTrackDeleted}; returns the queued keys. */
    private List<String> remove(UploadTrack upload) {
        trackRepository.remove(upload.id());
        trackRepository.queueObjectRemoval(upload.objectKeys());
        applicationEventPublisher.publishEvent(new UploadTrackDeleted(upload.id(), upload.owner()));
        return upload.objectKeys();
    }

    private UploadTrack owned(MemberId owner, TrackId id) {
        return trackRepository
                .find(id)
                .filter(upload -> upload.ownedBy(owner))
                .orElseThrow(() -> ExceptionCreator.create(TrackErrorCode.UPLOAD_NOT_FOUND));
    }

    /**
     * In the row's transaction: forgets the intents of {@code keys}. One already gone means the sweep took it (the
     * write outlived the one-hour orphan grace period) and its object is queued for removal: refuse the row.
     */
    private void claim(List<String> keys) {
        if (trackWriteJournal.claim(keys) != keys.size()) {
            throw ExceptionCreator.create(TrackErrorCode.STORAGE_UNAVAILABLE);
        }
    }
}
