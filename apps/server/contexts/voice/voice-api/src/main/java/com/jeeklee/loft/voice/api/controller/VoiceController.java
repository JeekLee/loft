package com.jeeklee.loft.voice.api.controller;

import com.jeeklee.loft.voice.api.api.VoiceApi;
import com.jeeklee.loft.voice.api.response.VoiceTokenResponse;
import com.jeeklee.loft.voice.application.service.VoiceService;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/voice/token}. The security chain has already required a session, the CSRF header and a finished
 * onboarding; the principal name is the user id.
 */
@RestController
@RequiredArgsConstructor
public class VoiceController implements VoiceApi {

    private final VoiceService voiceService;

    @Override
    public VoiceTokenResponse createVoiceToken(Principal principal) {
        return VoiceTokenResponse.of(voiceService.issueToken(principal.getName()));
    }
}
