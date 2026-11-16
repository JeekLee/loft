package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class NotificationAccountDeletion {
    private final NotificationRepository repository;
    private final NotificationPreferenceRepository preferences;
    private final MessageNotifications messages;

    public NotificationAccountDeletion(
            NotificationRepository repository,
            NotificationPreferenceRepository preferences,
            MessageNotifications messages) {
        this.repository = repository;
        this.preferences = preferences;
        this.messages = messages;
    }

    /**
     * The deleted user's own inbox and preferences go. Items about them in other inboxes stay and render neutral
     * (no name, no action), but message items lose their preview (M22 R30) and are pushed to their recipients. The
     * message BC's {@code MessagesForgotten} does the same under its locks (R32, closes the in-flight-send window); this
     * idempotent pass is the fallback for the messages flag off (no consumer) and a message cleanup that gave up.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UUID user) {
        repository.deleteInbox(user);
        preferences.delete(user);
        messages.forgetPreviews(user);
    }
}
