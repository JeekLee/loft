package com.jeeklee.loft.library.domain.exception;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum LibraryErrorCode implements ErrorCode {
    NOT_FOUND("LIB-001", "Library item or folder not found", ErrorType.NOT_FOUND),
    INVALID_NAME("LIB-002", "Folder name must be 1-40 code points without line breaks", ErrorType.BAD_REQUEST),
    DUPLICATE_NAME("LIB-003", "Folder name already exists here", ErrorType.CONFLICT),
    MAX_DEPTH("LIB-004", "Folder depth exceeds 10", ErrorType.CONFLICT),
    CYCLE("LIB-005", "Cannot move a folder into itself or its descendants", ErrorType.CONFLICT),
    MAX_FOLDERS("LIB-006", "Folder limit reached", ErrorType.CONFLICT),
    MAX_ITEMS("LIB-007", "Bag item limit reached", ErrorType.CONFLICT),
    DELETE_UPLOAD("LIB-008", "Delete the upload using the uploads endpoint", ErrorType.CONFLICT),
    UNPLAYABLE("LIB-009", "Saved track cannot be played; save it again to retry", ErrorType.CONFLICT),
    INVALID_DURATION("LIB-010", "Duration must be 1000-1200000 milliseconds", ErrorType.BAD_REQUEST),
    INVALID_BATCH_SIZE("LIB-011", "Batch must contain 1-50 distinct items", ErrorType.BAD_REQUEST);
    private final String code;
    private final String message;
    private final ErrorType type;
}
