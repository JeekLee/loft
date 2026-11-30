package com.jeeklee.loft.voice.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.voice.application.service.VoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Synchronous legacy after-commit handoff; LiveKit work stays on the voice infrastructure executor. */
@Component
@RequiredArgsConstructor
public class VoiceAccountRemoval {
    private final VoiceService voiceService;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted",
            consumer = "voice.user-deleted",
            after = "world.user-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        voiceService.removeDeletedUser(event.userId());
    }
}
