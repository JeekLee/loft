package dev.jeeklee.loft.identity.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.jeeklee.loft.shared.exception.AbstractException;
import dev.jeeklee.loft.shared.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

public final class IdentityAssertions {

    private IdentityAssertions() {}

    public static void assertFailsWith(ErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
