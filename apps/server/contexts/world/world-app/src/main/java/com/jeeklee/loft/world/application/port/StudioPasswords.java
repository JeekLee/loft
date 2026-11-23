package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;

/**
 * Checks a studio password for someone at the door (M4 S5, Ruling R4). Implemented in {@code world-infra} against
 * studio's application layer (BCrypt and the in-memory attempt counter). Slow and blocking: never call it on the actor
 * thread; the realtime adapter calls it on its own bounded executor and puts the result into {@code EnterStudio}.
 */
public interface StudioPasswords {

    /**
     * What the password grants: {@code PasswordOk(lockVersion)} for the right password of a locked studio, {@code
     * PASSWORD_WRONG}, {@code RATE_LIMITED} after too many wrong ones, and {@code NONE} when no password is needed or
     * the studio is unknown (the actor then answers with the matching STU error).
     */
    EntryGrant check(String studioId, ParticipantId participant, String password);
}
