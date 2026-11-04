package com.jeeklee.loft.moderation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.BadRequestException;
import com.jeeklee.loft.shared.exception.ConflictException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BlockTest {

    static final MemberId ALICE = new MemberId("0190f5a0-0000-7000-8000-000000000001");
    static final MemberId BOB = new MemberId("0190f5a0-0000-7000-8000-000000000002");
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
                .isEqualTo(ModerationErrorCode.CANNOT_BLOCK_SELF);
    }

    @Test
    void theTwoHundredAndFirstBlockIsRefused() {
        assertThat(Block.of(ALICE, BOB, Block.MAX_PER_BLOCKER - 1, NOW)).isNotNull();
        assertThatThrownBy(() -> Block.of(ALICE, BOB, Block.MAX_PER_BLOCKER, NOW))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(ModerationErrorCode.BLOCK_LIMIT_REACHED);
        assertThat(Block.MAX_PER_BLOCKER).isEqualTo(200);
    }

    @Test
    void timestampsKeepMicrosecondsLikeTheDatabase() {
        Block block = Block.of(ALICE, BOB, 0, Instant.parse("2026-11-05T10:00:00.123456789Z"));

        assertThat(block.createdAt()).isEqualTo(Instant.parse("2026-11-05T10:00:00.123456Z"));
    }

    @Test
    void pairIsTheSameWhicheverSideBlocked() {
        assertThat(BlockedPair.of(ALICE, BOB)).isEqualTo(BlockedPair.of(BOB, ALICE));
        assertThat(BlockedPair.of(ALICE, BOB).other(ALICE)).isEqualTo(BOB);
        assertThat(BlockedPair.of(ALICE, BOB).other(BOB)).isEqualTo(ALICE);
        assertThatThrownBy(() -> BlockedPair.of(ALICE, ALICE)).isInstanceOf(IllegalArgumentException.class);
    }
}
