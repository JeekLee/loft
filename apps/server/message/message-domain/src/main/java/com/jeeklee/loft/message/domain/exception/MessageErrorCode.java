package com.jeeklee.loft.message.domain.exception;

import com.jeeklee.loft.shared.exception.*;

/** Message BC errors (ADR-0030). MSG-001…008 are the send refusals in ruling R7's order; copy is user-facing. */
public enum MessageErrorCode implements ErrorCode {
    INVALID_BODY("MSG-001", "쪽지는 1–500자로 써 주세요", ErrorType.BAD_REQUEST),
    RECIPIENT_NOT_FOUND("MSG-002", "찾을 수 없는 사람이에요", ErrorType.NOT_FOUND),
    SELF("MSG-003", "나에게는 쪽지를 보낼 수 없어요", ErrorType.BAD_REQUEST),
    /** The recipient blocked the sender, or receives from nobody: one answer, so the block is never revealed. */
    NOT_RECEIVING("MSG-004", "쪽지를 받지 않는 사람이에요", ErrorType.FORBIDDEN),
    FRIENDS_ONLY("MSG-005", "친구에게서만 쪽지를 받는 사람이에요", ErrorType.FORBIDDEN),
    YOU_BLOCKED("MSG-006", "차단한 사람에게는 쪽지를 보낼 수 없어요", ErrorType.FORBIDDEN),
    DAILY_QUOTA("MSG-007", "오늘은 친구가 아닌 사람에게 더 보낼 수 없어요. 내일 다시 보내 주세요", ErrorType.TOO_MANY_REQUESTS),
    TOO_FAST("MSG-008", "너무 빨리 보내고 있어요. 잠시 뒤에 보내 주세요", ErrorType.TOO_MANY_REQUESTS),
    /** Unknown conversation, or one the caller is not in: the same 404, never 403 (existence is not revealed). */
    CONVERSATION_NOT_FOUND("MSG-009", "대화를 찾을 수 없어요", ErrorType.NOT_FOUND),
    INVALID_REQUEST("MSG-010", "쪽지 요청이 올바르지 않아요", ErrorType.BAD_REQUEST),
    /** A clientId already used for another recipient or text (the same code as a 409: never "delivered" by mistake). */
    CLIENT_ID_REUSED("MSG-010", "쪽지 요청이 올바르지 않아요", ErrorType.CONFLICT),
    /**
     * Reporting (ruling R26): a message the caller did not receive — their own, one in a conversation they are not in,
     * an unknown or purged one. One 404, so nothing about other people's messages is revealed.
     */
    MESSAGE_NOT_FOUND("MSG-011", "쪽지를 찾을 수 없어요", ErrorType.NOT_FOUND);
    private final String code, message;
    private final ErrorType type;

    MessageErrorCode(String code, String message, ErrorType type) {
        this.code = code;
        this.message = message;
        this.type = type;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public ErrorType type() {
        return type;
    }
}
