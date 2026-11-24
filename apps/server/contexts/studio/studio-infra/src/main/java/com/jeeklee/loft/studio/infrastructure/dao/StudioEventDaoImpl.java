package com.jeeklee.loft.studio.infrastructure.dao;

import com.jeeklee.loft.studio.application.dao.StudioEventDao;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.infrastructure.mapper.StudioEventEntityMapper;
import com.jeeklee.loft.studio.infrastructure.repository.jpa.JpaStudioEventRepository;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class StudioEventDaoImpl implements StudioEventDao {
    private final JpaStudioEventRepository jpa;

    StudioEventDaoImpl(JpaStudioEventRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<StudioEvent> find(String id) {
        return jpa.findById(id).map(StudioEventEntityMapper::toDomain);
    }

    @Override
    public List<StudioEvent> venue(String key) {
        return jpa.findByStudioId(key).stream()
                .map(StudioEventEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<StudioEvent> visible(Instant now) {
        return jpa.visible(now, now.plus(Duration.ofDays(30))).stream()
                .map(StudioEventEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<StudioEvent> visibleForVenue(String key, Instant now) {
        return jpa.visibleForVenue(key, now, now.plus(Duration.ofDays(30))).stream()
                .map(StudioEventEntityMapper::toDomain)
                .toList();
    }
}
