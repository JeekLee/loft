package com.jeeklee.loft.social.infrastructure.entity;

import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** Row of {@code loft.blocks} (Flyway V7). Converted by hand to and from {@link Block}. */
@Entity
@Table(name = "blocks")
public class BlockJpaEntity {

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

    public static BlockJpaEntity of(Block block) {
        return new BlockJpaEntity(
                new BlockJpaKey(block.blocker().value(), block.blocked().value()), block.createdAt());
    }

    public Block toDomain() {
        return Block.restore(new UserId(id.blockerId()), new UserId(id.blockedId()), createdAt);
    }
}
