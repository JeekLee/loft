package com.jeeklee.loft.notification.application.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationAccountDeletionCleanup {
    private final NotificationAccountDeletion notificationAccountDeletion;

    public void deleted(String userId) {
        notificationAccountDeletion.delete(UUID.fromString(userId));
    }
}
