package com.jeeklee.loft.voice.api.response;

import com.jeeklee.loft.voice.application.dto.VoiceToken;
import io.swagger.v3.oas.annotations.media.Schema;

/** {@code POST /api/voice/token}: what the browser passes to {@code Room.connect(url, token)}. */
@Schema(name = "VoiceToken", description = "A LiveKit join token and the URL to connect with it")
public record VoiceTokenResponse(
        @Schema(
                description = "LiveKit access token (JWT), valid 10 minutes; LiveKit refreshes it while connected",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String token,

        @Schema(
                description = "LiveKit URL (wss://…) for Room.connect",
                example = "wss://lk.loft.jeeklee.com",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String url) {

    public static VoiceTokenResponse of(VoiceToken token) {
        return new VoiceTokenResponse(token.token(), token.url());
    }

    @Override
    public String toString() {
        return "VoiceTokenResponse[token=***, url=" + url + "]";
    }
}
