package com.jeeklee.loft.message.domain.exception;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.*;
import org.junit.jupiter.api.Test;

class MessageErrorCodeTest {
    @Test
    void stableCodesStatusesAndCopy() {
        assertThat(MessageErrorCode.values())
                .extracting(MessageErrorCode::getCode)
                .containsExactly(
                        "MSG-001", "MSG-002", "MSG-003", "MSG-004", "MSG-005", "MSG-006", "MSG-007", "MSG-008",
                        "MSG-009", "MSG-010", "MSG-010", "MSG-011");
        assertThat(ExceptionCreator.create(MessageErrorCode.INVALID_BODY)).isInstanceOf(BadRequestException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.RECIPIENT_NOT_FOUND))
                .isInstanceOf(NotFoundException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.SELF)).isInstanceOf(BadRequestException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.NOT_RECEIVING)).isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.FRIENDS_ONLY)).isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.YOU_BLOCKED)).isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.DAILY_QUOTA)).isInstanceOf(TooManyRequestsException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.TOO_FAST)).isInstanceOf(TooManyRequestsException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.CONVERSATION_NOT_FOUND))
                .isInstanceOf(NotFoundException.class);
        assertThat(ExceptionCreator.create(MessageErrorCode.INVALID_REQUEST)).isInstanceOf(BadRequestException.class);
        // A clientId reused for a different message: the same code, as a conflict.
        assertThat(ExceptionCreator.create(MessageErrorCode.CLIENT_ID_REUSED)).isInstanceOf(ConflictException.class);
        assertThat(MessageErrorCode.CLIENT_ID_REUSED.getCode()).isEqualTo("MSG-010");
        // A message the caller may not report (sent it, not in it, unknown, purged): one 404 (ruling R26).
        assertThat(ExceptionCreator.create(MessageErrorCode.MESSAGE_NOT_FOUND)).isInstanceOf(NotFoundException.class);
        assertThat(MessageErrorCode.MESSAGE_NOT_FOUND.getMessage()).isEqualTo("쪽지를 찾을 수 없어요");
        // The block is never revealed: the copy is the receive-setting copy (ruling R7).
        assertThat(MessageErrorCode.NOT_RECEIVING.getMessage()).isEqualTo("쪽지를 받지 않는 사람이에요");
        assertThat(MessageErrorCode.YOU_BLOCKED.getMessage()).isEqualTo("차단한 사람에게는 쪽지를 보낼 수 없어요");
    }
}
