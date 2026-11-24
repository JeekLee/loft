package com.jeeklee.loft.social.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Primary key of {@code loft.blocks}: (blocker_id, blocked_id). */
@Embeddable
public class BlockJpaKey implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "blocker_id", nullable = false, updatable = false)
    private UUID blockerId;

    @Column(name = "blocked_id", nullable = false, updatable = false)
    private UUID blockedId;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected BlockJpaKey() {}

    public BlockJpaKey(UUID blockerId, UUID blockedId) {
        this.blockerId = blockerId;
        this.blockedId = blockedId;
    }

    public UUID blockerId() {
        return blockerId;
    }

    public UUID blockedId() {
        return blockedId;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof BlockJpaKey key && blockerId.equals(key.blockerId) && blockedId.equals(key.blockedId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(blockerId, blockedId);
    }
}
