package com.jeeklee.loft.voice.application.port;

import com.jeeklee.loft.voice.application.dto.VoiceToken;
import com.jeeklee.loft.voice.domain.model.room.VoiceParticipant;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;

/**
 * Signs LiveKit join tokens. The grants are fixed: join this room, subscribe, publish the microphone only; no data,
 * no camera, no admin, no own-metadata updates (Ruling R14, V1 report). Local work only (no network).
 */
public interface VoiceTokenIssuer {

    VoiceToken issue(VoiceRoom room, VoiceParticipant participant);
}
