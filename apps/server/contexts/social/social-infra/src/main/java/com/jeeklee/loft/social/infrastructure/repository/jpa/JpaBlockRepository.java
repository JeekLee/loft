package com.jeeklee.loft.social.infrastructure.repository.jpa;

import com.jeeklee.loft.social.infrastructure.entity.BlockJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.BlockJpaKey;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaBlockRepository extends JpaRepository<BlockJpaEntity, BlockJpaKey> {

    @Query("select count(b) from BlockJpaEntity b where b.id.blockerId = :blocker")
    int countByBlocker(@Param("blocker") UUID blocker);

    @Query("select b from BlockJpaEntity b where b.id.blockerId = :blocker order by b.createdAt desc, b.id.blockedId")
    List<BlockJpaEntity> findByBlockerNewestFirst(@Param("blocker") UUID blocker);

    @Query(
            value =
                    "select exists(select 1 from loft.blocks where (blocker_id = :a and blocked_id = :b) or (blocker_id = :b and blocked_id = :a))",
            nativeQuery = true)
    boolean existsEitherWay(@Param("a") UUID a, @Param("b") UUID b);

    @Modifying
    @Query("delete from BlockJpaEntity b where b.id.blockerId = :blocker and b.id.blockedId = :blocked")
    int deletePair(@Param("blocker") UUID blocker, @Param("blocked") UUID blocked);

    @Modifying
    @Query("delete from BlockJpaEntity b where b.id.blockerId = :member or b.id.blockedId = :member")
    int deleteInvolving(@Param("member") UUID member);
}
