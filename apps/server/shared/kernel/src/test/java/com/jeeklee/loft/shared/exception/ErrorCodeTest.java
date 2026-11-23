package com.jeeklee.loft.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ErrorCodeTest {

    private static final Pattern CODE_FORMAT = Pattern.compile("^[A-Z]{3}-\\d{3}$");

    @Test
    void creatorMapsTypeToSubclass() {
        AbstractException exception = ExceptionCreator.create(CommonErrorCode.NOT_FOUND);

        assertThat(exception).isInstanceOf(NotFoundException.class);
        assertThat(exception.errorCode().getCode()).isEqualTo("COM-404");
    }

    @Test
    void creatorCoversEveryType() {
        assertThat(ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST)).isInstanceOf(BadRequestException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED)).isInstanceOf(UnauthorizedException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.FORBIDDEN)).isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.NOT_FOUND)).isInstanceOf(NotFoundException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.CONFLICT)).isInstanceOf(ConflictException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.INTERNAL)).isInstanceOf(InternalServerException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.TOO_MANY_REQUESTS))
                .isInstanceOf(TooManyRequestsException.class);
        assertThat(ExceptionCreator.create(CommonErrorCode.PAYLOAD_TOO_LARGE))
                .isInstanceOf(PayloadTooLargeException.class);
    }

    @Test
    void payloadTooLargeIsA413() {
        assertThat(ErrorType.PAYLOAD_TOO_LARGE.status()).isEqualTo(413);
        assertThat(ExceptionCreator.create(CommonErrorCode.PAYLOAD_TOO_LARGE, new IllegalStateException()))
                .isInstanceOf(PayloadTooLargeException.class);
    }

    @Test
    void tooManyRequestsCarriesRetryAfter() {
        TooManyRequestsException limited =
                ExceptionCreator.tooManyRequests(CommonErrorCode.TOO_MANY_REQUESTS, Duration.ofMillis(1_200));

        assertThat(limited.errorCode().getCode()).isEqualTo("COM-429");
        assertThat(limited.retryAfter()).contains(Duration.ofMillis(1_200));
        assertThat(((TooManyRequestsException) ExceptionCreator.create(CommonErrorCode.TOO_MANY_REQUESTS)).retryAfter())
                .isEmpty();
    }

    @Test
    void creatorKeepsCauseForEveryType() {
        IllegalStateException cause = new IllegalStateException("connection reset");
        for (CommonErrorCode code : CommonErrorCode.values()) {
            AbstractException exception = ExceptionCreator.create(code, cause);

            assertThat(exception.getCause()).isSameAs(cause);
            assertThat(exception.errorCode()).isEqualTo(code);
            assertThat(exception).isInstanceOf(ExceptionCreator.create(code).getClass());
        }
    }

    @Test
    void creatorMapsTooManyRequests() {
        ErrorCode limited = new ErrorCode() {
            @Override
            public String getCode() {
                return "TST-429";
            }

            @Override
            public String getMessage() {
                return "Slow down";
            }

            @Override
            public ErrorType getType() {
                return ErrorType.TOO_MANY_REQUESTS;
            }
        };

        assertThat(ErrorType.TOO_MANY_REQUESTS.status()).isEqualTo(429);
        assertThat(ExceptionCreator.create(limited)).isInstanceOf(TooManyRequestsException.class);
        assertThat(ExceptionCreator.create(limited, new IllegalStateException()))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void creatorMapsServiceUnavailable() {
        ErrorCode unreachable = new ErrorCode() {
            @Override
            public String getCode() {
                return "TST-503";
            }

            @Override
            public String getMessage() {
                return "Try again";
            }

            @Override
            public ErrorType getType() {
                return ErrorType.SERVICE_UNAVAILABLE;
            }
        };

        assertThat(ErrorType.SERVICE_UNAVAILABLE.status()).isEqualTo(503);
        assertThat(ExceptionCreator.create(unreachable)).isInstanceOf(ServiceUnavailableException.class);
        assertThat(ExceptionCreator.create(unreachable, new IllegalStateException()))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void allCodesMatchFormat() {
        for (CommonErrorCode code : CommonErrorCode.values()) {
            assertThat(code.getCode()).matches(CODE_FORMAT);
        }
    }

    @Test
    void codeStatusMatchesType() {
        for (CommonErrorCode code : CommonErrorCode.values()) {
            assertThat(code.getCode()).isEqualTo("COM-" + code.getType().status());
        }
    }
}
