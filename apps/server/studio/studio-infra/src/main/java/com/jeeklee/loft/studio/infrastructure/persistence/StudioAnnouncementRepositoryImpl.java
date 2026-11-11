package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository;
import com.jeeklee.loft.studio.domain.model.*;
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
    public List<StudioId> studiosWithExpiredBefore(Instant cutoff) {
        return jpa.studiosWithExpiredBefore(cutoff).stream().map(StudioId::new).toList();
    }

    @Override
    public int purgeEndedBefore(StudioId studio, Instant cutoff) {
        return jpa.purgeEndedBefore(studio.value(), cutoff);
    }
}
