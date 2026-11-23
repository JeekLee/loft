package com.jeeklee.loft.notification.domain.exception;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.*;
import org.junit.jupiter.api.Test;

class NotificationErrorCodeTest {
    @Test
    void stableCodesAreBadRequests() {
        assertThat(NotificationErrorCode.values())
                .extracting(NotificationErrorCode::getCode)
                .containsExactly("NTF-001", "NTF-002", "NTF-003");
        for (var code : NotificationErrorCode.values())
            assertThat(ExceptionCreator.create(code)).isInstanceOf(BadRequestException.class);
    }
}
