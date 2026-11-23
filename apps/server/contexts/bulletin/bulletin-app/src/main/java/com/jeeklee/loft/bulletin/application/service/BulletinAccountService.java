package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.repository.NoticeRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Atomic cleanup after identity's account deletion has committed. */
@Service
public class BulletinAccountService {
    private final NoticeRepository notices;
    private final NoticeReaderService readers;

    public BulletinAccountService(NoticeRepository notices, NoticeReaderService readers) {
        this.notices = notices;
        this.readers = readers;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleteUser(AuthorId user) {
        readers.deleteUser(user);
        notices.anonymize(user);
    }
}
