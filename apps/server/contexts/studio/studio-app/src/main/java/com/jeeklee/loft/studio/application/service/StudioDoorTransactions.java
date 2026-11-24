package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.event.StudioDoorChanged;
import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class StudioDoorTransactions {
    private static final System.Logger LOG = System.getLogger(StudioDoorTransactions.class.getName());
    private final StudioRepository studios;
    private final DoorPhotoStore photos;
    private final ApplicationEventPublisher events;

    public StudioDoorTransactions(StudioRepository studios, DoorPhotoStore photos, ApplicationEventPublisher events) {
        this.studios = studios;
        this.photos = photos;
        this.events = events;
    }

    @Transactional
    public StudioView plate(MemberId owner, @Nullable DoorPlateColor color) {
        return changed(owned(owner).changePlateColor(color));
    }

    @Transactional
    public StudioView intro(MemberId owner, DoorIntro text) {
        return changed(owned(owner).changeDoorIntro(text));
    }

    @Transactional
    public long put(MemberId owner, byte[] png) {
        Studio current = owned(owner);
        long version = studios.nextDoorPhotoVersion(current.doorPhotoVersion());
        String key = "door-photos/" + current.id().value() + "/" + version + ".png";
        // Register before put: a failed/partial put is removed too. The sequence prevents key reuse after rollback.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int completion) {
                if (completion != STATUS_COMMITTED) {
                    try {
                        photos.discard(key);
                    } catch (RuntimeException e) {
                        LOG.log(
                                System.Logger.Level.WARNING,
                                "Image rollback cleanup deferred to durable reconciliation: " + key,
                                e);
                    }
                }
            }
        });
        photos.put(key, png);
        enqueueRemoval(current.doorPhoto());
        changed(current.replaceDoorPhoto(key, version));
        photos.confirm(key);
        return version;
    }

    @Transactional
    public void remove(MemberId owner) {
        removePhoto(owned(owner));
    }

    @Transactional
    public void removeAsAdmin(StudioId id) {
        removePhoto(locked(id));
    }

    private StudioView changed(Studio studio) {
        Studio saved = studios.save(studio);
        StudioView view = StudioView.of(saved);
        events.publishEvent(new StudioDoorChanged(saved.id(), view));
        return view;
    }

    private void removePhoto(Studio studio) {
        enqueueRemoval(studio.doorPhoto());
        changed(studio.removeDoorPhoto());
    }

    private void enqueueRemoval(@Nullable DoorPhoto photo) {
        if (photo != null) photos.delete(photo.key());
    }

    private Studio owned(MemberId owner) {
        Studio studio = studios.findActiveByOwner(owner)
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
        Studio current = locked(studio.id());
        if (!current.active()) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        return current;
    }

    private Studio locked(StudioId id) {
        return studios.lockById(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
    }
}
