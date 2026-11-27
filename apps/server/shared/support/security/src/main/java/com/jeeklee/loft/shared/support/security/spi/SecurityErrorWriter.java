package com.jeeklee.loft.shared.support.security.spi;

import com.jeeklee.loft.shared.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

public interface SecurityErrorWriter {
    default void write(HttpServletResponse response, ErrorCode errorCode, Exception exception) throws IOException {
        write(response, errorCode.getType().status(), errorCode, exception);
    }

    void write(HttpServletResponse response, int status, ErrorCode errorCode, Exception exception) throws IOException;
}
