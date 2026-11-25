package com.jeeklee.loft.world.infrastructure.external.studio;

import com.jeeklee.loft.studio.application.dto.PasswordCheck;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.service.StudioAccessService;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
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

    private final StudioQueries studioQueries;
    private final StudioAccessService studioAccessService;

    @Override
    public Loaded load() {
        return new Loaded(
                studioQueries.directory().stream()
                        .map(StudioDirectoryAdapter::entry)
                        .toList(),
                studioQueries.floors().stream()
                        .map(floor -> new FloorId(String.valueOf(floor.value())))
                        .toList());
    }

    @Override
    public Optional<StudioEntry> find(String studioId) {
        return studioQueries.directory().stream()
                .filter(view -> view.studioId().value().equals(studioId))
                .findFirst()
                .map(StudioDirectoryAdapter::entry);
    }

    @Override
    public Optional<String> allocatedTo(ParticipantId owner) {
        return studioQueries
                .ownedActive(new MemberId(owner.value()))
                .filter(view -> view.kind() == com.jeeklee.loft.studio.domain.model.studio.StudioKind.ALLOCATED)
                .map(view -> view.studioId().value());
    }

    @Override
    public EntryGrant check(String studioId, ParticipantId participant, String password) {
        StudioId id;
        try {
            id = new StudioId(studioId);
        } catch (IllegalArgumentException e) {
            return EntryGrant.NONE; // no such studio: the actor answers STU-005
        }
        return grant(studioAccessService.admit(id, new MemberId(participant.value()), password));
    }

    /** A studio as the world shows it; a public studio's door is on the hall (floor 1). */
    static StudioEntry entry(StudioView view) {
        MemberId owner = view.ownerId();
        return new StudioEntry(
                new StudioInfo(
                        view.studioId().value(),
                        view.name().value(),
                        owner(owner),
                        view.locked(),
                        new FloorId(String.valueOf(view.location().floor().value())),
                        view.location().slot().value(),
                        switch (view.kind()) {
                            case PUBLIC -> StudioKind.PUBLIC;
                            case ALLOCATED -> StudioKind.ALLOCATED;
                        },
                        view.plateColor() == null ? "" : view.plateColor().name(),
                        view.doorIntro().value(),
                        view.doorPhotoVersion(),
                        view.design().id(),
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

    private static @Nullable ParticipantId owner(@Nullable MemberId owner) {
        return owner == null ? null : new ParticipantId(owner.value());
    }
}
