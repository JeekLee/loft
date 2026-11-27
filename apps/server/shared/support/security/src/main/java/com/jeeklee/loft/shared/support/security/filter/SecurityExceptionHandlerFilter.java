package com.jeeklee.loft.shared.support.security.filter;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import com.jeeklee.loft.shared.support.security.spi.SecurityExceptionObserver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

/** The single boundary for expected failures thrown by security filters. Not a servlet filter bean. */
@RequiredArgsConstructor
public class SecurityExceptionHandlerFilter extends OncePerRequestFilter {
    private final SecurityErrorWriter securityErrorWriter;
    private final List<SecurityExceptionObserver> securityExceptionObservers;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (AbstractException exception) {
            handle(request, response, exception);
        }
    }

    /** Also used by the realtime handshake hook when invoked outside the HTTP filter chain. */
    public void handle(HttpServletRequest request, HttpServletResponse response, AbstractException exception)
            throws IOException {
        securityExceptionObservers.forEach(observer -> observer.onException(request, exception));
        // Account-session cleanup still runs before responding, as in the original guard. Once
        // downstream has committed a response, preserve it and propagate the original failure.
        if (response.isCommitted()) {
            throw exception;
        }
        securityErrorWriter.write(response, status(exception), exception.errorCode(), exception);
    }

    static int status(AbstractException exception) {
        if (exception instanceof BadRequestException) return 400;
        if (exception instanceof UnauthorizedException) return 401;
        if (exception instanceof ForbiddenException) return 403;
        if (exception instanceof NotFoundException) return 404;
        if (exception instanceof ConflictException) return 409;
        if (exception instanceof PayloadTooLargeException) return 413;
        if (exception instanceof TooManyRequestsException) return 429;
        if (exception instanceof ServiceUnavailableException) return 503;
        return 500;
    }
}
