package com.jeeklee.loft.moderation.infrastructure.persistence;

import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** Row of {@code loft.blocks} (Flyway V900, renumbered at merge). Converted by hand to and from {@link Block}. */
@Entity
@Table(name = "blocks")
class BlockJpaEntity {

    @EmbeddedId
    private BlockJpaKey id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected BlockJpaEntity() {}

    private BlockJpaEntity(BlockJpaKey id, Instant createdAt) {
        this.id = id;
        this.createdAt = createdAt;
    }

    static BlockJpaEntity of(Block block) {
        return new BlockJpaEntity(
                new BlockJpaKey(block.blocker().uuid(), block.blocked().uuid()), block.createdAt());
    }

    Block toDomain() {
        return Block.restore(MemberId.of(id.blockerId()), MemberId.of(id.blockedId()), createdAt);
    }
}
