package com.jeeklee.loft.gathering.infrastructure.persistence;

import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;

import com.jeeklee.loft.gathering.application.dao.GatheringDao;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class GatheringDaoImpl implements GatheringDao {
    private final JpaGatheringRepository jpa;

    GatheringDaoImpl(JpaGatheringRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<StudioGathering> find(String id) {
        return jpa.findById(id).map(GatheringEntityMapper::toDomain);
    }

    @Override
    public List<StudioGathering> venue(String key) {
        return jpa.findByVenueKey(key).stream()
                .map(GatheringEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<StudioGathering> visible(Instant now) {
        return jpa.visible(now, now.plus(Duration.ofDays(30))).stream()
                .map(GatheringEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<StudioGathering> visibleForVenue(String key, Instant now) {
        return jpa.visibleForVenue(key, now, now.plus(Duration.ofDays(30))).stream()
                .map(GatheringEntityMapper::toDomain)
                .toList();
    }
}
