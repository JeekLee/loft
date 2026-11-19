package com.jeeklee.loft.gathering.domain.exception;

import com.jeeklee.loft.shared.exception.*;

public enum GatheringErrorCode implements ErrorCode {
    INVALID_TEXT("GTH-001", "제목은 1–40자, 내용은 300자까지 써 주세요", ErrorType.BAD_REQUEST),
    PAST_START("GTH-002", "시작 시간이 지났어요", ErrorType.BAD_REQUEST),
    FAR_START("GTH-003", "앞으로 30일 안에 시작해야 해요", ErrorType.BAD_REQUEST),
    TOO_SHORT("GTH-004", "이벤트는 30분 이상이어야 해요", ErrorType.BAD_REQUEST),
    TOO_LONG("GTH-005", "이벤트는 12시간 이하여야 해요", ErrorType.BAD_REQUEST),
    CAP("GTH-006", "예정 이벤트는 장소마다 최대 5개예요", ErrorType.CONFLICT),
    OVERLAP("GTH-007", "같은 장소의 다른 이벤트와 시간이 겹쳐요", ErrorType.CONFLICT),
    STALE_VERSION("GTH-008", "다른 창에서 바뀌었어요. 새로 읽고 다시 해 주세요", ErrorType.CONFLICT),
    NOT_FOUND("GTH-009", "이벤트를 찾을 수 없어요", ErrorType.NOT_FOUND),
    NOT_ALLOWED("GTH-010", "이 이벤트를 관리할 수 없어요", ErrorType.FORBIDDEN),
    WRONG_STATE("GTH-011", "지금은 이 이벤트를 바꿀 수 없어요", ErrorType.CONFLICT),
    VENUE_NOT_MANAGEABLE("GTH-012", "이벤트를 만들 수 있는 장소가 아니에요", ErrorType.FORBIDDEN),
    INVALID_REQUEST("GTH-013", "이벤트 요청이 올바르지 않아요", ErrorType.BAD_REQUEST),
    START_FIXED("GTH-014", "진행 중인 이벤트의 시작은 바꿀 수 없어요", ErrorType.BAD_REQUEST),
    END_PAST("GTH-015", "끝나는 시간은 지금보다 뒤여야 해요", ErrorType.BAD_REQUEST),
    NOT_VISITABLE("GTH-016", "지금 찾아갈 수 있는 작업실 이벤트가 아니에요", ErrorType.NOT_FOUND);
    private final String code, message;
    private final ErrorType type;

    GatheringErrorCode(String code, String message, ErrorType type) {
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
