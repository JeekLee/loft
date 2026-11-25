package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.repository.NoticeReaderRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NoticeReaderService {
    @Transactional
    public void seenForCaller(String user) {
        seen(NoticeIds.viewer(user));
    }

    private final NoticeReaderRepository noticeReaderRepository;
    private final Clock clock;

    @Transactional
    public void seen(AuthorId user) {
        noticeReaderRepository.save(new NoticeReader(user, clock.instant().truncatedTo(ChronoUnit.MICROS)));
    }

    @Transactional
    public void deleteUser(AuthorId user) {
        noticeReaderRepository.delete(user);
    }
}
