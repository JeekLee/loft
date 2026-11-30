package com.jeeklee.loft.shared.support.security.filter;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.support.security.jwt.*;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtAuthenticationFilterTest {
    @Test
    void authenticatesTempWithinRequestAndRestoresContext() throws Exception {
        var resolver = mock(JwtResolver.class);
        var cookies = new CookieUtil(false);
        var principal = new JwtPrincipal(
                "id", List.of(new SimpleGrantedAuthority("ROLE_TEMP")), "fid", 0, Instant.now(), TokenKind.TEMP);
        when(resolver.resolve("fixture", TokenKind.TEMP)).thenReturn(principal);
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("LOFT_TEMP", "fixture"));
        var previous = SecurityContextHolder.getContext();
        new JwtAuthenticationFilter(resolver, cookies, r -> false)
                .doFilter(request, new MockHttpServletResponse(), (req, res) -> {
                    assertThat(SecurityContextHolder.getContext()
                                    .getAuthentication()
                                    .getPrincipal())
                            .isSameAs(principal);
                    assertThat(SecurityContextHolder.getContext()
                                    .getAuthentication()
                                    .getCredentials())
                            .isNull();
                });
        assertThat(SecurityContextHolder.getContext()).isSameAs(previous);
    }

    @Test
    void absentCookiesAndExplicitBypassDoNotAuthenticate() throws Exception {
        var resolver = mock(JwtResolver.class);
        var request = new MockHttpServletRequest();
        var filter = new JwtAuthenticationFilter(resolver, new CookieUtil(false), r -> false);
        filter.doFilter(request, new MockHttpServletResponse(), (a, b) -> {});
        request = new MockHttpServletRequest();
        request.setCookies(new Cookie("LOFT_ACCESS", "fixture"));
        new JwtAuthenticationFilter(resolver, new CookieUtil(false), r -> true)
                .doFilter(request, new MockHttpServletResponse(), (a, b) -> {});
        verifyNoInteractions(resolver);
    }

    @Test
    void duplicateCookiesAreRejected() {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("LOFT_ACCESS", "one"), new Cookie("LOFT_ACCESS", "two"));
        assertThatThrownBy(() -> new JwtAuthenticationFilter(mock(JwtResolver.class), new CookieUtil(false), r -> false)
                        .doFilter(request, new MockHttpServletResponse(), (a, b) -> {}))
                .isInstanceOf(AbstractException.class);
    }

    @Test
    void cookiesAreHostOnlyLaxAndSymmetricallyDeleted() {
        var cookies = new CookieUtil(true);
        var issued = cookies.create("REFRESH", "fixture", java.time.Duration.ofDays(30));
        var cleared = cookies.clear("REFRESH");
        assertThat(issued.getName()).isEqualTo("__Host-LOFT_REFRESH");
        assertThat(issued.getDomain()).isNull();
        assertThat(issued.getPath()).isEqualTo("/");
        assertThat(issued.isSecure()).isTrue();
        assertThat(issued.isHttpOnly()).isTrue();
        assertThat(issued.getSameSite()).isEqualTo("Lax");
        assertThat(cleared.getName()).isEqualTo(issued.getName());
        assertThat(cleared.getMaxAge()).isZero();
    }
}
