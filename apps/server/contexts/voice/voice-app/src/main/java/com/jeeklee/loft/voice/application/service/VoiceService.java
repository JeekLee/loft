package com.jeeklee.loft.voice.application.service;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.voice.application.dto.VoiceToken;
import com.jeeklee.loft.voice.application.port.VoiceDirectory;
import com.jeeklee.loft.voice.application.port.VoiceRoomAdmin;
import com.jeeklee.loft.voice.application.port.VoiceTokenIssuer;
import com.jeeklee.loft.voice.domain.model.room.VoiceParticipant;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;

/**
 * Voice use cases: a join token for the building's room, and removing a deleted account from it.
 *
 * <p>Not a component: {@code voice-infra}'s configuration creates it only when {@code loft.features.voice} is on
 * ({@code com.jeeklee.loft.voice.application.VoiceFeature}), so with the flag off no voice bean exists.
 */
public class VoiceService {

    private final VoiceDirectory directory;
    private final VoiceTokenIssuer tokens;
    private final VoiceRoomAdmin rooms;

    public VoiceService(VoiceDirectory directory, VoiceTokenIssuer tokens, VoiceRoomAdmin rooms) {
        this.directory = directory;
        this.tokens = tokens;
        this.rooms = rooms;
    }

    /**
     * A join token for the building's room. The caller is logged in and onboarded (security chain); an account
     * without a profile (deleted meanwhile) gets 401 {@code COM-401}.
     */
    public VoiceToken issueToken(String userId) {
        String name = directory
                .displayName(userId)
                .orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED));
        return tokens.issue(room(), new VoiceParticipant(userId, name));
    }

    /** Disconnects a deleted account from the room (fire and forget; see {@link VoiceRoomAdmin}). */
    public void removeDeletedUser(String userId) {
        rooms.removeParticipantAsync(room(), userId);
    }

    private VoiceRoom room() {
        return VoiceRoom.ofWorld(directory.worldId());
    }
}
