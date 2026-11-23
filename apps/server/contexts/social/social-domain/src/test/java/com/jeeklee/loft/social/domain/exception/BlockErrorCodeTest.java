package com.jeeklee.loft.social.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorType;
import org.junit.jupiter.api.Test;

class BlockErrorCodeTest {
    @Test
    void wireCodesTypesAndMessagesStayFrozen() {
        assertThat(BlockErrorCode.values())
                .containsExactly(
                        BlockErrorCode.CANNOT_BLOCK_SELF,
                        BlockErrorCode.USER_NOT_FOUND,
                        BlockErrorCode.BLOCK_LIMIT_REACHED);
        check(BlockErrorCode.CANNOT_BLOCK_SELF, "MOD-001", ErrorType.BAD_REQUEST, "You cannot block yourself");
        check(BlockErrorCode.USER_NOT_FOUND, "MOD-002", ErrorType.NOT_FOUND, "User not found");
        check(BlockErrorCode.BLOCK_LIMIT_REACHED, "MOD-003", ErrorType.CONFLICT, "You can block at most 200 people");
    }

    private static void check(BlockErrorCode code, String value, ErrorType type, String message) {
        assertThat(code.getCode()).isEqualTo(value);
        assertThat(code.getType()).isEqualTo(type);
        assertThat(code.getMessage()).isEqualTo(message);
    }
}
