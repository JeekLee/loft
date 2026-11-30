package com.jeeklee.loft.shared.support.security.jwt;

import com.jeeklee.loft.shared.support.security.dto.UserPrincipal;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Verified claims only: no account lookup or BC dependency. */
public record JwtPrincipal(
        String userId,
        List<SimpleGrantedAuthority> authorities,
        String familyId,
        long authVersion,
        Instant expiresAt,
        TokenKind kind)
        implements UserPrincipal {
    public JwtPrincipal {
        authorities = List.copyOf(authorities);
    }

    @Override
    public String getUserId() {
        return userId;
    }

    @Override
    public List<SimpleGrantedAuthority> getAuthorities() {
        return authorities;
    }
}
