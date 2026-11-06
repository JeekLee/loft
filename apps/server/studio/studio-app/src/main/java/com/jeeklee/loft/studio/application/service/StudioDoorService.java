package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.StudioDoorChanged;
import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.DoorIntro;
import com.jeeklee.loft.studio.domain.model.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.Studio;
import com.jeeklee.loft.studio.domain.model.StudioId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StudioDoorService {
    private final StudioRepository studios;
    private final DoorPhotoStore photos;
    private final DoorPhotoValidator validator;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final Map<String, byte[]> cache = new LinkedHashMap<>();

    public StudioDoorService(
            StudioRepository studios,
            DoorPhotoStore photos,
            DoorPhotoValidator validator,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactions) {
        this.studios = studios;
        this.photos = photos;
        this.validator = validator;
        this.events = events;
        this.transaction = new TransactionTemplate(transactions);
    }

    public StudioView plate(MemberId owner, @Nullable DoorPlateColor color) {
        return Objects.requireNonNull(
                transaction.execute(status -> changed(owned(owner).changePlateColor(color))));
    }

    public StudioView intro(MemberId owner, String intro) {
        DoorIntro text = DoorIntro.of(intro);
        return Objects.requireNonNull(
                transaction.execute(status -> changed(owned(owner).changeDoorIntro(text))));
    }

    public long put(MemberId owner, byte[] raw) {
        byte[] png = validator.validate(raw);
        return Objects.requireNonNull(transaction.execute(status -> {
            Studio current = owned(owner);
            long version = studios.nextDoorPhotoVersion(current.doorPhotoVersion());
            String key = "door-photos/" + current.id().value() + "/" + version + ".png";
            // Register before put: a failed/partial put is removed too. The sequence prevents key reuse after rollback.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int completion) {
                    if (completion != STATUS_COMMITTED) photos.delete(key);
                }
            });
            photos.put(key, png);
            changed(current.replaceDoorPhoto(key, version));
            deleteAfterCommit(current.doorPhoto());
            return version;
        }));
    }

    public void remove(MemberId owner) {
        transaction.executeWithoutResult(status -> removePhoto(owned(owner)));
    }
    /** Authentication and DB-backed ADMIN authorization are enforced by the /api/admin security chain. */
    public void removeAsAdmin(StudioId id) {
        transaction.executeWithoutResult(status -> removePhoto(locked(id)));
    }

    public byte[] read(StudioId id, long version) {
        Studio studio = studios.findById(id).filter(Studio::active).orElseThrow(StudioDoorService::missing);
        DoorPhoto photo = studio.doorPhoto();
        if (photo == null || photo.version() != version) throw missing();
        synchronized (cache) {
            byte[] bytes = cache.get(photo.key());
            if (bytes == null) {
                bytes = photos.read(photo.key());
                if (cache.size() >= 512) cache.remove(cache.keySet().iterator().next());
                cache.put(photo.key(), bytes);
            }
            return bytes.clone();
        }
    }
    /** Ended studios keep their image key in history so return/revoke cleanup can be retried safely. */
    public void cleanup(StudioId id) {
        studios.findById(id).map(Studio::doorPhoto).ifPresent(photo -> photos.delete(photo.key()));
    }

    private StudioView changed(Studio studio) {
        Studio saved = studios.save(studio);
        StudioView view = StudioView.of(saved);
        events.publishEvent(new StudioDoorChanged(saved.id(), view));
        return view;
    }

    private void removePhoto(Studio studio) {
        changed(studio.removeDoorPhoto());
        deleteAfterCommit(studio.doorPhoto());
    }

    private void deleteAfterCommit(@Nullable DoorPhoto photo) {
        if (photo == null) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                photos.delete(photo.key());
            }
        });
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

    private static RuntimeException missing() {
        return ExceptionCreator.create(StudioErrorCode.NO_DOOR_PHOTO);
    }
}
