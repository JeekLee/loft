package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BulletinAccountDeletionCleanup {
    private final BulletinAccountService bulletinAccountService;

    public void onUserDeleted(String userId) {
        bulletinAccountService.deleteUser(new AuthorId(userId));
    }
}
