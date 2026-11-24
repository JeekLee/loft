package com.jeeklee.archfixture.library.infrastructure.repository.jpa;

import com.jeeklee.archfixture.library.infrastructure.entity.TrackJpaEntity;
import org.springframework.data.repository.Repository;

public interface JpaTrackRepository extends Repository<TrackJpaEntity, Long> {}
