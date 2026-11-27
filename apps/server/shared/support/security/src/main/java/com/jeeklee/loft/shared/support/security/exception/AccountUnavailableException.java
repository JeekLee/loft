package com.jeeklee.loft.shared.support.security.exception;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.UnauthorizedException;

/** A stale authenticated session must be invalidated before responding. */
public class AccountUnavailableException extends UnauthorizedException {
    public AccountUnavailableException() {
        super(CommonErrorCode.UNAUTHENTICATED);
    }
}
