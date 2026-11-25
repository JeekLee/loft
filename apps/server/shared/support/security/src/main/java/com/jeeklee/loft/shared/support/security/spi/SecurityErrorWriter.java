package com.jeeklee.loft.shared.support.security.spi;

import com.jeeklee.loft.shared.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

public interface SecurityErrorWriter {
    void write(HttpServletResponse response, ErrorCode errorCode, Exception exception) throws IOException;
}
