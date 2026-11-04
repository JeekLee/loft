package com.jeeklee.loft.voice.api;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.voice.api.response.VoiceTokenResponse;
import com.jeeklee.loft.voice.application.service.VoiceService;
import com.jeeklee.loft.voice.domain.exception.VoiceErrorCode;
import java.security.Principal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/voice/token}. The security chain has already required a session, the CSRF header and a finished
 * onboarding; the principal name is the user id. {@link VoiceService} exists only when {@code loft.features.voice}
 * is on (voice-infra's configuration); without it the endpoint answers 404 {@code VOC-001} (Ruling R17).
 *
 * <p>TODO(M3 V3): {@code @RateLimited} 10/min per user (Ruling R11) once V3's annotation is on main.
 */
@RestController
public class VoiceController implements VoiceApi {

    private final ObjectProvider<VoiceService> voice;

    public VoiceController(ObjectProvider<VoiceService> voice) {
        this.voice = voice;
    }

    @Override
    public VoiceTokenResponse createVoiceToken(Principal principal) {
        VoiceService service = voice.getIfAvailable();
        if (service == null) {
            throw ExceptionCreator.create(VoiceErrorCode.VOICE_DISABLED);
        }
        return VoiceTokenResponse.of(service.issueToken(principal.getName()));
    }
}
