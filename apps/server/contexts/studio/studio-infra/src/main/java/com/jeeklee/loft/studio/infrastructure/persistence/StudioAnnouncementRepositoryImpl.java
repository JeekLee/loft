package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
class StudioAnnouncementRepositoryImpl implements StudioAnnouncementRepository {
    private final JpaStudioAnnouncementRepository jpa;

    StudioAnnouncementRepositoryImpl(JpaStudioAnnouncementRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public List<StudioAnnouncement> findByStudio(StudioId id) {
        return jpa.findByStudioId(id.value()).stream()
                .map(StudioAnnouncementEntityMapper::toDomain)
                .toList();
    }

    @Override
    public StudioAnnouncement save(StudioAnnouncement item) {
        return StudioAnnouncementEntityMapper.toDomain(jpa.saveAndFlush(StudioAnnouncementEntityMapper.toEntity(item)));
    }

    @Override
    public int deleteByStudio(StudioId id) {
        return jpa.deleteForStudio(id.value());
    }

    @Override
    public int purgeEndedBefore(Instant cutoff, int batchSize) {
        return jpa.purgeEndedBefore(cutoff, batchSize);
    }
}
