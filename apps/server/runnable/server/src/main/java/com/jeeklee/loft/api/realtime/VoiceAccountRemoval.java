package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.voice.application.service.VoiceService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A deleted account leaves the voice room at once (V4), next to {@link RealtimeLoginRevocation} closing its sockets.
 * Here, not in the voice BC: voice may not depend on identity (CONTEXT_MAP), and the composition root's realtime
 * adapter is where identity events meet other BCs. The LiveKit call runs on voice's own executor; this listener only
 * hands it over, so the delete request is never slowed or failed by LiveKit. Nothing happens when voice is switched
 * off ({@code loft.features.voice}).
 */
@Component
public class VoiceAccountRemoval {

    private final ObjectProvider<VoiceService> voice;

    public VoiceAccountRemoval(ObjectProvider<VoiceService> voice) {
        this.voice = voice;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserDeleted(UserDeletedEvent event) {
        voice.ifAvailable(service -> service.removeDeletedUser(event.userId().value()));
    }
}
