package com.jeeklee.loft.bulletin.infrastructure.repository;

import com.jeeklee.loft.bulletin.application.repository.NoticeReaderRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import com.jeeklee.loft.bulletin.infrastructure.repository.jpa.JpaNoticeReaderRepository;
import org.springframework.stereotype.Repository;

@Repository
class NoticeReaderRepositoryImpl implements NoticeReaderRepository {
    private final JpaNoticeReaderRepository jpa;

    NoticeReaderRepositoryImpl(JpaNoticeReaderRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void save(NoticeReader reader) {
        jpa.upsert(reader.userId().value(), reader.lastSeenAt());
    }

    @Override
    public void delete(AuthorId user) {
        jpa.deleteById(user.value());
    }
}
