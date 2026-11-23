package com.jeeklee.loft.bulletin.infrastructure.persistence;

import com.jeeklee.loft.bulletin.application.repository.NoticeRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Optional;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

@Repository
class NoticeRepositoryImpl implements NoticeRepository {
    private final JpaNoticeRepository jpa;

    NoticeRepositoryImpl(JpaNoticeRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Notice> findById(NoticeId id) {
        return jpa.findById(id.value()).map(NoticeEntityMapper::toDomain);
    }

    @Override
    public Notice save(Notice notice) {
        try {
            return NoticeEntityMapper.toDomain(jpa.saveAndFlush(NoticeEntityMapper.toEntity(notice)));
        } catch (OptimisticLockingFailureException e) {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        }
    }

    @Override
    public void delete(Notice notice) {
        try {
            jpa.delete(NoticeEntityMapper.toEntity(notice));
            jpa.flush();
        } catch (OptimisticLockingFailureException e) {
            throw ExceptionCreator.create(CommonErrorCode.CONFLICT, e);
        }
    }

    @Override
    public void anonymize(AuthorId author) {
        jpa.anonymize(author.value());
    }
}
