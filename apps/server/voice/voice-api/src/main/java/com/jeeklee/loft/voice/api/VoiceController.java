package com.jeeklee.loft.voice.api;

import com.jeeklee.loft.voice.api.response.VoiceTokenResponse;
import com.jeeklee.loft.voice.application.VoiceFeature;
import com.jeeklee.loft.voice.application.service.VoiceService;
import java.security.Principal;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/voice/token}. The security chain has already required a session, the CSRF header and a finished
 * onboarding; the principal name is the user id. Exists only while {@code loft.features.voice} is on (Ruling R17,
 * the same switch as moderation's endpoints); off, the path answers like any unknown one (404 {@code COM-404}).
 */
@RestController
@ConditionalOnProperty(name = VoiceFeature.ENABLED_PROPERTY, havingValue = "true")
public class VoiceController implements VoiceApi {

    private final VoiceService voice;

    public VoiceController(VoiceService voice) {
        this.voice = voice;
    }

    @Override
    public VoiceTokenResponse createVoiceToken(Principal principal) {
        return VoiceTokenResponse.of(voice.issueToken(principal.getName()));
    }
}
