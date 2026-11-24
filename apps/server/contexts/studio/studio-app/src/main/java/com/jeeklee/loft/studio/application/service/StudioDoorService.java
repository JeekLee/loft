package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class StudioDoorService {
    private final StudioRepository studios;
    private final DoorPhotoStore photos;
    private final DoorPhotoValidator validator;
    private final StudioDoorTransactions transactions;
    private final Map<String, byte[]> cache = new LinkedHashMap<>();

    public StudioDoorService(
            StudioRepository studios,
            DoorPhotoStore photos,
            DoorPhotoValidator validator,
            StudioDoorTransactions transactions) {
        this.studios = studios;
        this.photos = photos;
        this.validator = validator;
        this.transactions = transactions;
    }

    public StudioView plate(MemberId owner, @Nullable DoorPlateColor color) {
        return transactions.plate(owner, color);
    }

    public StudioView intro(MemberId owner, String intro) {
        DoorIntro text = DoorIntro.of(intro);
        return transactions.intro(owner, text);
    }

    public long put(MemberId owner, byte[] raw) {
        byte[] png = validator.validate(raw);
        return transactions.put(owner, png);
    }

    public void remove(MemberId owner) {
        transactions.remove(owner);
    }
    /** Authentication and DB-backed ADMIN authorization are enforced by the /api/admin security chain. */
    public void removeAsAdmin(StudioId id) {
        transactions.removeAsAdmin(id);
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

    private static RuntimeException missing() {
        return ExceptionCreator.create(StudioErrorCode.NO_DOOR_PHOTO);
    }
}
