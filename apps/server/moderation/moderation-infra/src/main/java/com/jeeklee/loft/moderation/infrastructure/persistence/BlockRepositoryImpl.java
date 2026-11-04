package com.jeeklee.loft.moderation.infrastructure.persistence;

import com.jeeklee.loft.moderation.application.dao.BlockDao;
import com.jeeklee.loft.moderation.application.repository.BlockRepository;
import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.stereotype.Repository;

/** JPA adapter for {@link BlockRepository} and {@link BlockDao} over {@code loft.blocks}. */
@Repository
class BlockRepositoryImpl implements BlockRepository, BlockDao {

    /** First key of the two-key advisory lock: "moderation blocks" (the second is the blocker's hash). */
    static final int BLOCKS_LOCK_SPACE = 0x4D4F4401; // "MOD\1"

    private final JpaBlockRepository jpa;
    private final EntityManager entityManager;

    BlockRepositoryImpl(JpaBlockRepository jpa, EntityManager entityManager) {
        this.jpa = jpa;
        this.entityManager = entityManager;
    }

    /**
     * A transaction-scoped PostgreSQL advisory lock on the blocker: concurrent adds of one blocker run one after the
     * other, so the count they check is the committed one (200 cap). Released at commit or rollback.
     */
    @Override
    public void lockBlocksOf(MemberId blocker) {
        entityManager
                .createNativeQuery("select 1 from pg_advisory_xact_lock(?1, hashtext(?2))")
                .setParameter(1, BLOCKS_LOCK_SPACE)
                .setParameter(2, blocker.value())
                .getSingleResult();
    }

    @Override
    public boolean exists(MemberId blocker, MemberId blocked) {
        return jpa.existsById(new BlockJpaKey(blocker.uuid(), blocked.uuid()));
    }

    @Override
    public int countByBlocker(MemberId blocker) {
        return jpa.countByBlocker(blocker.uuid());
    }

    @Override
    public void add(Block block) {
        // persist, never merge: the row is new (the use case checked under the lock).
        entityManager.persist(BlockJpaEntity.of(block));
        entityManager.flush();
    }

    @Override
    public boolean remove(MemberId blocker, MemberId blocked) {
        return jpa.deletePair(blocker.uuid(), blocked.uuid()) > 0;
    }

    @Override
    public int removeAllInvolving(MemberId member) {
        return jpa.deleteInvolving(member.uuid());
    }

    @Override
    public List<Block> blocksBy(MemberId blocker) {
        return jpa.findByBlockerNewestFirst(blocker.uuid()).stream()
                .map(BlockJpaEntity::toDomain)
                .toList();
    }

    @Override
    public List<Block> blocksInvolving(MemberId member) {
        return jpa.findInvolving(member.uuid()).stream()
                .map(BlockJpaEntity::toDomain)
                .toList();
    }
}
