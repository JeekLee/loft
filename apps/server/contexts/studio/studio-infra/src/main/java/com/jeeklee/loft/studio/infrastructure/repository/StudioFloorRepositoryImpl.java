package com.jeeklee.loft.studio.infrastructure.repository;

import com.jeeklee.loft.studio.application.repository.StudioFloorRepository;
import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.infrastructure.entity.StudioFloorJpaEntity;
import com.jeeklee.loft.studio.infrastructure.repository.jpa.JpaStudioFloorRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * JPA adapter for {@link StudioFloorRepository} over {@code loft.studio_floor}. The allocation lock is
 * {@code select ... for update} on the floor-2 row, which always exists and is never deleted. Locking one fixed
 * row (rather than every floor row) matters: under READ COMMITTED a waiting {@code for update} over all rows would
 * not see a floor the previous approval inserted, and both would add the same floor. After the lock, every query
 * is a new statement and sees what the previous holder committed.
 */
@Repository
@RequiredArgsConstructor
class StudioFloorRepositoryImpl implements StudioFloorRepository {

    private final JpaStudioFloorRepository jpaStudioFloorRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<FloorNumber> lockForAllocation() {
        if (jpaStudioFloorRepository.lockByNumber(FloorNumber.FIRST_ALLOCATABLE).isEmpty()) {
            throw new IllegalStateException("studio_floor row 2 (the allocation lock) is missing");
        }
        return findAll();
    }

    @Override
    public List<FloorNumber> findAll() {
        return jpaStudioFloorRepository.findAllByOrderByNumberAsc().stream()
                .map(floor -> new FloorNumber(floor.number()))
                .toList();
    }

    @Override
    public void add(FloorNumber floor, Instant now) {
        if (!floor.allocatable()) {
            throw new IllegalArgumentException("Floor " + floor + " is not an allocation floor");
        }
        jpaStudioFloorRepository.saveAndFlush(new StudioFloorJpaEntity(floor.value(), now));
    }
}
