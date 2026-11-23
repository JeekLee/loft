package com.jeeklee.loft.social.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.BadRequestException;
import com.jeeklee.loft.shared.exception.ConflictException;
import com.jeeklee.loft.social.domain.exception.BlockErrorCode;
import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BlockTest {

    static final UserId ALICE = UserId.of("0190f5a0-0000-7000-8000-000000000001");
    static final UserId BOB = UserId.of("0190f5a0-0000-7000-8000-000000000002");
    static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");

    @Test
    void blocksAnotherMember() {
        Block block = Block.of(ALICE, BOB, 0, NOW);

        assertThat(block.blocker()).isEqualTo(ALICE);
        assertThat(block.blocked()).isEqualTo(BOB);
        assertThat(block.createdAt()).isEqualTo(NOW);
        assertThat(block.involves(ALICE)).isTrue();
        assertThat(block.involves(BOB)).isTrue();
    }

    @Test
    void selfBlockIsRefused() {
        assertThatThrownBy(() -> Block.of(ALICE, ALICE, 0, NOW))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(BlockErrorCode.CANNOT_BLOCK_SELF);
    }

    @Test
    void theTwoHundredAndFirstBlockIsRefused() {
        assertThat(Block.of(ALICE, BOB, Block.MAX_PER_BLOCKER - 1, NOW)).isNotNull();
        assertThatThrownBy(() -> Block.of(ALICE, BOB, Block.MAX_PER_BLOCKER, NOW))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(BlockErrorCode.BLOCK_LIMIT_REACHED);
        assertThat(Block.MAX_PER_BLOCKER).isEqualTo(200);
    }

    @Test
    void timestampsKeepMicrosecondsLikeTheDatabase() {
        Block block = Block.of(ALICE, BOB, 0, Instant.parse("2026-11-05T10:00:00.123456789Z"));

        assertThat(block.createdAt()).isEqualTo(Instant.parse("2026-11-05T10:00:00.123456Z"));
    }
}
