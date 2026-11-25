package com.jeeklee.loft.bulletin.infrastructure.repository;

import com.jeeklee.loft.bulletin.application.repository.NoticeReaderRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import com.jeeklee.loft.bulletin.infrastructure.repository.jpa.JpaNoticeReaderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class NoticeReaderRepositoryImpl implements NoticeReaderRepository {
    private final JpaNoticeReaderRepository jpaNoticeReaderRepository;

    @Override
    public void save(NoticeReader reader) {
        jpaNoticeReaderRepository.upsert(reader.userId().value(), reader.lastSeenAt());
    }

    @Override
    public void delete(AuthorId user) {
        jpaNoticeReaderRepository.deleteById(user.value());
    }
}
