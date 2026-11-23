package com.jeeklee.loft.identity.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.BadRequestException;
import com.jeeklee.loft.shared.exception.ConflictException;
import com.jeeklee.loft.shared.exception.ErrorType;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.exception.ForbiddenException;
import com.jeeklee.loft.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;

class IdentityErrorCodeTest {

    @Test
    void codesMatchTheContract() {
        assertThat(IdentityErrorCode.INVALID_NICKNAME.code()).isEqualTo("IDN-001");
        assertThat(IdentityErrorCode.RESERVED_NICKNAME.code()).isEqualTo("IDN-002");
        assertThat(IdentityErrorCode.NICKNAME_TAGS_EXHAUSTED.code()).isEqualTo("IDN-003");
        assertThat(IdentityErrorCode.ONBOARDING_REQUIRED.code()).isEqualTo("IDN-004");
        assertThat(IdentityErrorCode.USER_NOT_FOUND.code()).isEqualTo("IDN-005");
        assertThat(IdentityErrorCode.UNKNOWN_AVATAR_OPTION.code()).isEqualTo("IDN-006");
    }

    @Test
    void typesMapToHttpExceptions() {
        assertThat(IdentityErrorCode.INVALID_NICKNAME.type()).isEqualTo(ErrorType.BAD_REQUEST);
        assertThat(ExceptionCreator.create(IdentityErrorCode.INVALID_NICKNAME)).isInstanceOf(BadRequestException.class);
        assertThat(ExceptionCreator.create(IdentityErrorCode.RESERVED_NICKNAME))
                .isInstanceOf(BadRequestException.class);
        assertThat(ExceptionCreator.create(IdentityErrorCode.NICKNAME_TAGS_EXHAUSTED))
                .isInstanceOf(ConflictException.class);
        assertThat(ExceptionCreator.create(IdentityErrorCode.ONBOARDING_REQUIRED))
                .isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND)).isInstanceOf(NotFoundException.class);
        assertThat(ExceptionCreator.create(IdentityErrorCode.UNKNOWN_AVATAR_OPTION))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void codesFollowTheIdnFormat() {
        for (IdentityErrorCode code : IdentityErrorCode.values()) {
            assertThat(code.code()).matches("IDN-\\d{3}");
            assertThat(code.message()).isNotBlank();
        }
    }
}
