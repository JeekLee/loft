package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.application.event.UploadTrackDeleted;
import com.jeeklee.loft.library.application.port.TrackWriteJournal;
import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.exception.TrackErrorCode;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.Cover;
import com.jeeklee.loft.library.domain.model.track.StorageQuota;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.lock.AdvisoryLock;
import com.jeeklee.loft.shared.lock.LockNamespace;
import java.time.Clock;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Short upload database steps; called through the injected proxy by TrackService. */
@Service
public class UploadTrackTransactions {
    private final TrackRepository uploads;
    private final TrackWriteJournal journal;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public UploadTrackTransactions(
            TrackRepository uploads, TrackWriteJournal journal, ApplicationEventPublisher events, Clock clock) {
        this.uploads = uploads;
        this.journal = journal;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public void upload(MemberId owner, UploadTrack upload, List<String> journaled) {
        StorageQuota.requireRoom(uploads.usedBytes(owner), upload.storedBytes());
        uploads.add(upload);
        claim(journaled);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public UploadTrack update(MemberId owner, TrackId id, @Nullable TrackTitle title) {
        UploadTrack upload = owned(owner, id);
        if (title != null) {
            upload = upload.rename(title);
        }
        uploads.update(upload);
        return upload;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @AdvisoryLock(namespace = LockNamespace.UPLOAD_OWNER, key = "#owner.value()")
    public UploadTrack replaceCover(
            MemberId owner, TrackId id, Cover cover, List<String> released, List<String> journaled) {
        UploadTrack fresh = owned(owner, id);
        UploadTrack changed = fresh.replaceCover(cover);
        StorageQuota.requireRoom(uploads.usedBytes(owner), changed.storedBytes() - fresh.storedBytes());
        uploads.update(changed);
        fresh.coverKey().ifPresent(released::add);
        uploads.queueObjectRemoval(released);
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
        List<UploadTrack> all = uploads.byOwner(owner);
        all.forEach(upload -> released.addAll(remove(upload)));
        return all.size();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(List<String> keys) {
        keys.forEach(key -> journal.record(key, clock.instant()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void discard(List<String> left, List<String> journaled) {
        if (!left.isEmpty()) {
            uploads.queueObjectRemoval(left);
        }
        journaled.forEach(journal::remove);
    }

    /** Removes the row, queues its objects and publishes {@link UploadTrackDeleted}; returns the queued keys. */
    private List<String> remove(UploadTrack upload) {
        uploads.remove(upload.id());
        uploads.queueObjectRemoval(upload.objectKeys());
        events.publishEvent(new UploadTrackDeleted(upload.id(), upload.owner()));
        return upload.objectKeys();
    }

    private UploadTrack owned(MemberId owner, TrackId id) {
        return uploads.find(id)
                .filter(upload -> upload.ownedBy(owner))
                .orElseThrow(() -> ExceptionCreator.create(TrackErrorCode.UPLOAD_NOT_FOUND));
    }

    /**
     * In the row's transaction: forgets the intents of {@code keys}. One already gone means the sweep took it (the
     * write outlived the one-hour orphan grace period) and its object is queued for removal: refuse the row.
     */
    private void claim(List<String> keys) {
        if (journal.claim(keys) != keys.size()) {
            throw ExceptionCreator.create(TrackErrorCode.STORAGE_UNAVAILABLE);
        }
    }
}
