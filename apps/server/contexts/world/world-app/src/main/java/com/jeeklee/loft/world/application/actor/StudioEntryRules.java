package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import org.jspecify.annotations.Nullable;

/** The studio entry rules that need no world state (M4 plan S4). */
final class StudioEntryRules {

    /** People inside one studio at once, disconnect grace included (performers too). */
    static final int CAPACITY = 8;

    /** How far outside a door's (or the exit's) rectangle the feet may be: 1.5 tiles, like a seat (R25). */
    static final int DOOR_REACH_PX = 48;

    private StudioEntryRules() {}

    /**
     * Why the lock keeps {@code entrant} out, or null when it does not: an open studio and its owner pass; anyone else
     * needs a password check that succeeded against the studio's current lock version (Review Focus 2).
     */
    static @Nullable StudioEntryError lockRefusal(StudioEntry studio, ParticipantId entrant, EntryGrant grant) {
        if (!studio.info().locked() || studio.info().ownedBy(entrant)) {
            return null;
        }
        return switch (grant) {
            case EntryGrant.Privileged p -> null;
            case EntryGrant.Banned b -> StudioEntryError.PASSWORD_REQUIRED;
            case EntryGrant.None g -> StudioEntryError.PASSWORD_REQUIRED;
            case EntryGrant.PasswordWrong g -> StudioEntryError.WRONG_PASSWORD;
            case EntryGrant.RateLimited g -> StudioEntryError.TOO_MANY_ATTEMPTS;
            case EntryGrant.PasswordOk ok ->
                ok.lockVersion() == studio.lockVersion() ? null : StudioEntryError.PASSWORD_REQUIRED;
        };
    }
}
