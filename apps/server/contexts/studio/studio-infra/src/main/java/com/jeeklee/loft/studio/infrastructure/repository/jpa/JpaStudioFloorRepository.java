package com.jeeklee.loft.studio.infrastructure.repository.jpa;

import com.jeeklee.loft.studio.infrastructure.entity.StudioFloorJpaEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaStudioFloorRepository extends JpaRepository<StudioFloorJpaEntity, Integer> {

    /** {@code select ... for update} on one floor row. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from StudioFloorJpaEntity f where f.number = :number")
    Optional<StudioFloorJpaEntity> lockByNumber(@Param("number") int number);

    List<StudioFloorJpaEntity> findAllByOrderByNumberAsc();
}
