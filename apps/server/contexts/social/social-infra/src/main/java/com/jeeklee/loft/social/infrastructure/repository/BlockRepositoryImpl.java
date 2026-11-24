package com.jeeklee.loft.social.infrastructure.repository;

import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.shared.setting.database.lock.PgAdvisoryLocks;
import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.repository.BlockRepository;
import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.infrastructure.entity.BlockJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.BlockJpaKey;
import com.jeeklee.loft.social.infrastructure.repository.jpa.JpaBlockRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link BlockRepository} and {@link BlockDao} over {@code loft.blocks}. */
@Repository
class BlockRepositoryImpl implements BlockRepository, BlockDao {

    private final JpaBlockRepository jpa;
    private final PgAdvisoryLocks locks;
    private final EntityManager entityManager;

    BlockRepositoryImpl(JpaBlockRepository jpa, EntityManager entityManager, PgAdvisoryLocks locks) {
        this.jpa = jpa;
        this.locks = locks;
        this.entityManager = entityManager;
    }

    @Override
    public void lockBlocksOf(UserId blocker) {
        locks.lock(LockNamespace.BLOCK, blocker.value().toString());
    }

    @Override
    public boolean exists(UserId blocker, UserId blocked) {
        return jpa.existsById(new BlockJpaKey(blocker.value(), blocked.value()));
    }

    @Override
    public int countByBlocker(UserId blocker) {
        return jpa.countByBlocker(blocker.value());
    }

    @Override
    public void add(Block block) {
        // persist, never merge: the row is new (the use case checked under the lock).
        entityManager.persist(BlockJpaEntity.of(block));
        entityManager.flush();
    }

    @Override
    public boolean remove(UserId blocker, UserId blocked) {
        return jpa.deletePair(blocker.value(), blocked.value()) > 0;
    }

    @Override
    public int removeAllInvolving(UserId member) {
        return jpa.deleteInvolving(member.value());
    }

    @Override
    public boolean existsEitherWay(UserId a, UserId b) {
        return jpa.existsEitherWay(a.value(), b.value());
    }

    @Override
    public List<Block> blocksBy(UserId blocker) {
        return jpa.findByBlockerNewestFirst(blocker.value()).stream()
                .map(BlockJpaEntity::toDomain)
                .toList();
    }
}
