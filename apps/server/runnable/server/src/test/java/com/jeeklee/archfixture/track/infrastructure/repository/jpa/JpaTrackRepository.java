package com.jeeklee.archfixture.track.infrastructure.repository.jpa;

import com.jeeklee.archfixture.track.infrastructure.entity.TrackJpaEntity;
import org.springframework.data.repository.Repository;

public interface JpaTrackRepository extends Repository<TrackJpaEntity, Long> {}
