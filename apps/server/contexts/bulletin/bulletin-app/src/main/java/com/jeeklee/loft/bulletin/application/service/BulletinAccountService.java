package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.repository.NoticeRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Atomic cleanup after identity's account deletion has committed. */
@Service
@RequiredArgsConstructor
public class BulletinAccountService {
    private final NoticeRepository notices;
    private final NoticeReaderService readers;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleteUser(AuthorId user) {
        readers.deleteUser(user);
        notices.anonymize(user);
    }
}
