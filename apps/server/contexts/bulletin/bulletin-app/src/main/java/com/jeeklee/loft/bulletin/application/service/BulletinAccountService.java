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
    private final NoticeRepository noticeRepository;
    private final NoticeReaderService noticeReaderService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleteUser(AuthorId user) {
        noticeReaderService.deleteUser(user);
        noticeRepository.anonymize(user);
    }
}
