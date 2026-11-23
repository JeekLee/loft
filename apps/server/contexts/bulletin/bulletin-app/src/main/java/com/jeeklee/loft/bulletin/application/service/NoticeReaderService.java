package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.application.repository.NoticeReaderRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeReaderService {
    private final NoticeReaderRepository readers;
    private final Clock clock;

    public NoticeReaderService(NoticeReaderRepository readers, Clock clock) {
        this.readers = readers;
        this.clock = clock;
    }

    @Transactional
    public void seen(AuthorId user) {
        readers.save(new NoticeReader(user, clock.instant().truncatedTo(ChronoUnit.MICROS)));
    }

    @Transactional
    public void deleteUser(AuthorId user) {
        readers.delete(user);
    }
}
