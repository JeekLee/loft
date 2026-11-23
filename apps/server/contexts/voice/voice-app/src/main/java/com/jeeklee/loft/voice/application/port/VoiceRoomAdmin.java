package com.jeeklee.loft.voice.application.port;

import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;

/**
 * LiveKit's server API, limited to what voice uses (Ruling R18: no subscription calls — clients enforce hearing with
 * publisher-side permissions).
 */
public interface VoiceRoomAdmin {

    /**
     * Removes a participant from a room. Returns at once: the call runs on the adapter's own executor, and a
     * failure is logged and counted, never thrown. A participant who is not in the room is not an error.
     */
    void removeParticipantAsync(VoiceRoom room, String identity);
}
