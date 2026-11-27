package com.jeeklee.loft.shared.support.security.spi;

import com.jeeklee.loft.shared.exception.AbstractException;
import jakarta.servlet.http.HttpServletRequest;

/** Side effects run before the shared error response is written. */
@FunctionalInterface
public interface SecurityExceptionObserver {
    void onException(HttpServletRequest request, AbstractException exception);
}
