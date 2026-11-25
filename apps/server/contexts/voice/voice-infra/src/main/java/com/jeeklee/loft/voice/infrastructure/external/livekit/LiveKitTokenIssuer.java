package com.jeeklee.loft.voice.infrastructure.external.livekit;

import com.jeeklee.loft.voice.application.dto.VoiceToken;
import com.jeeklee.loft.voice.application.port.VoiceTokenIssuer;
import com.jeeklee.loft.voice.domain.model.room.VoiceParticipant;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;
import com.jeeklee.loft.voice.infrastructure.config.LiveKitProperties;
import io.livekit.server.AccessToken;
import io.livekit.server.CanPublish;
import io.livekit.server.CanPublishData;
import io.livekit.server.CanPublishSources;
import io.livekit.server.CanSubscribe;
import io.livekit.server.CanUpdateOwnMetadata;
import io.livekit.server.RoomJoin;
import io.livekit.server.RoomName;
import java.time.Clock;
import java.util.Date;
import java.util.List;
import lombok.RequiredArgsConstructor;

/**
 * Signs join tokens with the LiveKit server SDK. Grants exactly (Ruling R14, V1 report "Concerns" 3): {@code
 * roomJoin} for one room, {@code canSubscribe}, {@code canPublish} limited to {@code microphone}, {@code
 * canPublishData=false}, {@code canUpdateOwnMetadata=false}; no admin, create, list, record, hidden or agent grants.
 * Hearing is enforced by the clients' publisher-side subscription permissions (Ruling R18), not by the token.
 */
@RequiredArgsConstructor
public class LiveKitTokenIssuer implements VoiceTokenIssuer {

    /** LiveKit's name for {@code TrackSource.MICROPHONE} in a token. */
    static final String MICROPHONE = "microphone";

    private final LiveKitProperties liveKitProperties;
    private final Clock clock;

    @Override
    public VoiceToken issue(VoiceRoom room, VoiceParticipant participant) {
        AccessToken token = new AccessToken(liveKitProperties.apiKey(), liveKitProperties.apiSecret());
        token.setIdentity(participant.identity());
        token.setName(participant.name());
        // Expiration from the injected clock (the SDK's own TTL would read the system clock).
        token.setExpiration(Date.from(clock.instant().plus(liveKitProperties.tokenTtl())));
        token.addGrants(
                new RoomJoin(true),
                new RoomName(room.name()),
                new CanSubscribe(true),
                new CanPublish(true),
                new CanPublishSources(List.of(MICROPHONE)),
                new CanPublishData(false),
                new CanUpdateOwnMetadata(false));
        return new VoiceToken(token.toJwt(), liveKitProperties.url());
    }
}
