package com.jeeklee.loft.notification.application.service;

import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class NotificationAccountDeletion {
    private final NotificationRepository repository;
    private final NotificationPreferenceRepository preferences;
    private final NotificationChanges changes;

    public NotificationAccountDeletion(
            NotificationRepository repository,
            NotificationPreferenceRepository preferences,
            NotificationChanges changes) {
        this.repository = repository;
        this.preferences = preferences;
        this.changes = changes;
    }

    /**
     * The deleted user's own inbox and preferences go. Items about them in other inboxes stay and render neutral
     * (no name, no action), but message items lose their preview (M22 R30) and are pushed to their recipients.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UUID user) {
        repository.deleteInbox(user);
        preferences.delete(user);
        repository.forgetMessagePreviews(user).forEach(c -> changes.changed(c.recipient(), List.of(c.id())));
    }
}
