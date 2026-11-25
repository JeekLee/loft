package com.jeeklee.loft.voice.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.voice.api.api.VoiceApi;
import com.jeeklee.loft.voice.api.response.VoiceTokenResponse;
import com.jeeklee.loft.voice.application.service.VoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/voice/token}. The security chain has already required a session, the CSRF header and a finished
 * onboarding; the callerId name is the user id.
 */
@RestController
@RequiredArgsConstructor
public class VoiceController implements VoiceApi {

    private final VoiceService voiceService;

    @Override
    public VoiceTokenResponse createVoiceToken(@CurrentUserId String callerId) {
        return VoiceTokenResponse.of(voiceService.issueToken(callerId));
    }
}
