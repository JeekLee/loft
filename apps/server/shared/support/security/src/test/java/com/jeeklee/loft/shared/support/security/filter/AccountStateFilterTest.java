package com.jeeklee.loft.shared.support.security.filter;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ForbiddenException;
import com.jeeklee.loft.shared.support.security.spi.AccountSecurityPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class AccountStateFilterTest {
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void delegatesTheOriginalRequestAndPrincipalAndPropagatesTheBcException() throws Exception {
        var policy = mock(AccountSecurityPolicy.class);
        var filter = new AccountStateFilter(policy);
        var request = new MockHttpServletRequest("GET", "/app/api/me");
        request.setContextPath("/app");
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("principal", null, "ROLE_USER"));
        var chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        verify(policy).checkRequest("principal", request);
        assertThat(chain.getRequest()).isSameAs(request);
        var failure = new ForbiddenException(CommonErrorCode.FORBIDDEN);
        doThrow(failure).when(policy).checkRequest("principal", request);
        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain()))
                .isSameAs(failure);
    }
}
