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

    public NotificationAccountDeletion(
            NotificationRepository repository, NotificationPreferenceRepository preferences) {
        this.repository = repository;
        this.preferences = preferences;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UUID recipient) {
        repository.deleteInbox(recipient);
        preferences.delete(recipient);
    }
}
