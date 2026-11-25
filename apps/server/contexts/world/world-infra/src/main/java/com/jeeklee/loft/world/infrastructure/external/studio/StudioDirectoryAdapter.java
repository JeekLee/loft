package com.jeeklee.loft.world.infrastructure.external.studio;

import com.jeeklee.loft.studio.application.dto.PasswordCheck;
import com.jeeklee.loft.studio.application.dto.StudioData;
import com.jeeklee.loft.studio.application.service.StudioAccessService;
import com.jeeklee.loft.studio.application.service.StudioQueryPresentationService;
import com.jeeklee.loft.world.application.dto.EntryGrant;
import com.jeeklee.loft.world.application.port.OwnStudios;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioPasswords;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The world's studio ports ({@link StudioDirectory}, {@link StudioPasswords}) on studio's application layer
 * (CONTEXT_MAP: world → studio, M4 S5). Studio types never cross into the world model: ids and names go over as
 * values. Both are blocking (database, BCrypt): callers keep them off the actor thread.
 */
@Component
@RequiredArgsConstructor
public class StudioDirectoryAdapter implements StudioDirectory, StudioPasswords, OwnStudios {

    private final StudioQueryPresentationService studioQueryPresentationService;
    private final StudioAccessService studioAccessService;

    @Override
    public Loaded load() {
        return new Loaded(
                studioQueryPresentationService.directoryData().stream()
                        .map(StudioDirectoryAdapter::entry)
                        .toList(),
                studioQueryPresentationService.floorNumbers().stream()
                        .map(floor -> new FloorId(String.valueOf(floor)))
                        .toList());
    }

    @Override
    public Optional<StudioEntry> find(String studioId) {
        return studioQueryPresentationService.directoryData().stream()
                .filter(view -> view.studioId().equals(studioId))
                .findFirst()
                .map(StudioDirectoryAdapter::entry);
    }

    @Override
    public Optional<String> allocatedTo(ParticipantId owner) {
        return studioQueryPresentationService
                .ownedActiveData(owner.value())
                .filter(view -> "ALLOCATED".equals(view.kind()))
                .map(view -> view.studioId());
    }

    @Override
    public EntryGrant check(String studioId, ParticipantId participant, String password) {
        return grant(studioAccessService.admitMember(studioId, participant.value(), password));
    }

    /** A studio as the world shows it; a public studio's door is on the hall (floor 1). */
    static StudioEntry entry(StudioData view) {
        String owner = view.ownerId();
        return new StudioEntry(
                new StudioInfo(
                        view.studioId(),
                        view.name(),
                        owner(owner),
                        view.locked(),
                        new FloorId(String.valueOf(view.floor())),
                        view.slot(),
                        "PUBLIC".equals(view.kind()) ? StudioKind.PUBLIC : StudioKind.ALLOCATED,
                        view.plateColor() == null ? "" : view.plateColor(),
                        view.doorIntro(),
                        view.doorPhotoVersion(),
                        view.design(),
                        view.announcementsRevision()),
                view.lockVersion());
    }

    /** No password needed, or no such studio: {@code NONE}, and the actor gives the answer (in, or STU-005). */
    static EntryGrant grant(PasswordCheck check) {
        return switch (check) {
            case PasswordCheck.Banned ban -> new EntryGrant.Banned(ban.retryAfterMinutes());
            case PasswordCheck.Privileged regular -> new EntryGrant.Privileged();
            case PasswordCheck.Required required -> EntryGrant.NONE;
            case PasswordCheck.Ok ok -> new EntryGrant.PasswordOk(ok.lockVersion());
            case PasswordCheck.Wrong wrong -> EntryGrant.PASSWORD_WRONG;
            case PasswordCheck.RateLimited limited -> EntryGrant.RATE_LIMITED;
            case PasswordCheck.NotLocked open -> EntryGrant.NONE;
            case PasswordCheck.NotFound missing -> EntryGrant.NONE;
        };
    }

    private static @Nullable ParticipantId owner(@Nullable String owner) {
        return owner == null ? null : new ParticipantId(owner);
    }
}
