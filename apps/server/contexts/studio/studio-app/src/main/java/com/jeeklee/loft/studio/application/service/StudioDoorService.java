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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StudioDoorService {
    private final StudioRepository studioRepository;
    private final DoorPhotoStore doorPhotoStore;
    private final DoorPhotoValidator doorPhotoValidator;
    private final StudioDoorTransactions studioDoorTransactions;
    private final Map<String, byte[]> cache = new LinkedHashMap<>();

    public StudioView plate(MemberId owner, @Nullable DoorPlateColor color) {
        return studioDoorTransactions.plate(owner, color);
    }

    public StudioView intro(MemberId owner, String intro) {
        DoorIntro text = DoorIntro.of(intro);
        return studioDoorTransactions.intro(owner, text);
    }

    public long put(MemberId owner, byte[] raw) {
        byte[] png = doorPhotoValidator.validate(raw);
        return studioDoorTransactions.put(owner, png);
    }

    public void remove(MemberId owner) {
        studioDoorTransactions.remove(owner);
    }
    /** Authentication and DB-backed ADMIN authorization are enforced by the /api/admin security chain. */
    public void removeAsAdmin(StudioId id) {
        studioDoorTransactions.removeAsAdmin(id);
    }

    public byte[] read(StudioId id, long version) {
        Studio studio = studioRepository.findById(id).filter(Studio::active).orElseThrow(StudioDoorService::missing);
        DoorPhoto photo = studio.doorPhoto();
        if (photo == null || photo.version() != version) throw missing();
        synchronized (cache) {
            byte[] cached = cache.get(photo.key());
            if (cached != null) return cached.clone();
        }
        byte[] loaded = doorPhotoStore.read(photo.key());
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
        studioRepository.findById(id).map(Studio::doorPhoto).ifPresent(photo -> doorPhotoStore.delete(photo.key()));
    }

    private static RuntimeException missing() {
        return ExceptionCreator.create(StudioErrorCode.NO_DOOR_PHOTO);
    }
}
