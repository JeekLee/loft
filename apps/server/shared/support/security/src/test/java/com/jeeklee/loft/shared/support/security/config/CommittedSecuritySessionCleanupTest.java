package com.jeeklee.loft.shared.support.security.config;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ForbiddenException;
import com.jeeklee.loft.shared.support.security.exception.AccountUnavailableException;
import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class CommittedSecuritySessionCleanupTest {
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyAMissingAccountInvalidatesTheSessionEvenWhenCommitted(boolean missingAccount) throws Exception {
        var request = new MockHttpServletRequest();
        var session = new MockHttpSession();
        request.setSession(session);
        var authentication = new TestingAuthenticationToken("user", null, "ROLE_USER");
        SecurityContextHolder.getContext().setAuthentication(authentication);
        var response = new MockHttpServletResponse();
        response.getWriter().write("SUCCESS");
        response.flushBuffer();
        var failure =
                missingAccount ? new AccountUnavailableException() : new ForbiddenException(CommonErrorCode.FORBIDDEN);
        var writer = mock(SecurityErrorWriter.class);
        var filter = new SecurityExceptionHandlerFilter(
                writer, List.of(new SecuritySupportConfig().invalidateUnavailableAccount()));
        assertThatThrownBy(() -> filter.handle(request, response, failure)).isSameAs(failure);
        assertThat(session.isInvalid()).isEqualTo(missingAccount);
        if (missingAccount)
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        else assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(authentication);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("SUCCESS");
        verifyNoInteractions(writer);
    }
}
