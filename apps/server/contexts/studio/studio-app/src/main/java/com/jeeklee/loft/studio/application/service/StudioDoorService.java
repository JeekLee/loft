package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.StudioDoorChanged;
import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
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
    private static final System.Logger LOG = System.getLogger(StudioDoorService.class.getName());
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
            byte[] cached = cache.get(photo.key());
            if (cached != null) return cached.clone();
        }
        byte[] loaded = photos.read(photo.key());
        synchronized (cache) {
            byte[] cached = cache.get(photo.key());
            if (cached != null) return cached.clone();
            if (cache.size() >= 512) cache.remove(cache.keySet().iterator().next());
            cache.put(photo.key(), loaded);
            return loaded.clone();
        }
    }

    /** Before committing an end transition, enqueue its historical image in that same transaction. */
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

    private static RuntimeException missing() {
        return ExceptionCreator.create(StudioErrorCode.NO_DOOR_PHOTO);
    }
}
