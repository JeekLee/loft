package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.application.repository.StudioNoticeRepository;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link StudioNoticeRepository} over {@code loft.studio_notice}. */
@Repository
class StudioNoticeRepositoryImpl implements StudioNoticeRepository {

    private final JpaStudioNoticeRepository jpa;

    StudioNoticeRepositoryImpl(JpaStudioNoticeRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<StudioNotice> findById(NoticeId id) {
        return jpa.findById(id.value()).map(StudioNoticeEntityMapper::toDomain);
    }

    @Override
    public List<StudioNotice> findUnacked(MemberId recipient) {
        return jpa.findByRecipientIdAndAckedAtIsNullOrderByCreatedAtAscIdAsc(recipient.value()).stream()
                .map(StudioNoticeEntityMapper::toDomain)
                .toList();
    }

    @Override
    public StudioNotice save(StudioNotice notice) {
        return StudioNoticeEntityMapper.toDomain(jpa.saveAndFlush(StudioNoticeEntityMapper.toEntity(notice)));
    }
}
