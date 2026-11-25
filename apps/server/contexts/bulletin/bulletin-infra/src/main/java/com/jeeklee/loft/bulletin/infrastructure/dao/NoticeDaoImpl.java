package com.jeeklee.loft.bulletin.infrastructure.dao;

import com.jeeklee.loft.bulletin.application.dao.NoticeDao;
import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import com.jeeklee.loft.bulletin.infrastructure.mapper.NoticeEntityMapper;
import com.jeeklee.loft.bulletin.infrastructure.repository.jpa.JpaNoticeReaderRepository;
import com.jeeklee.loft.bulletin.infrastructure.repository.jpa.JpaNoticeRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class NoticeDaoImpl implements NoticeDao {
    private static final Sort ORDER =
            Sort.by(Sort.Order.desc("pinned"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private final JpaNoticeRepository jpaNoticeRepository;
    private final JpaNoticeReaderRepository jpaNoticeReaderRepository;

    @Override
    public List<NoticeView> latest(int limit) {
        return jpaNoticeRepository.findAll(PageRequest.of(0, limit, ORDER)).stream()
                .map(NoticeEntityMapper::toDomain)
                .map(NoticeView::of)
                .toList();
    }

    @Override
    public List<NoticeView> all() {
        return jpaNoticeRepository.findAll(ORDER).stream()
                .map(NoticeEntityMapper::toDomain)
                .map(NoticeView::of)
                .toList();
    }

    @Override
    public NoticeReader reader(AuthorId user) {
        return jpaNoticeReaderRepository
                .findById(user.value())
                .map(e -> new NoticeReader(user, e.lastSeenAt()))
                .orElseGet(() -> new NoticeReader(user, null));
    }

    @Override
    public boolean anyCreatedAfter(@Nullable Instant seen) {
        return seen == null ? jpaNoticeRepository.count() > 0 : jpaNoticeRepository.existsByCreatedAtAfter(seen);
    }
}
