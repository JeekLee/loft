package com.jeeklee.archfixture.library.infrastructure.persistence;

import org.springframework.data.repository.Repository;

public interface JpaTrackRepository extends Repository<TrackJpaEntity, Long> {}
