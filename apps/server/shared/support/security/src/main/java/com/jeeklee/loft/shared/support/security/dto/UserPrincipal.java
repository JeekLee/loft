package com.jeeklee.loft.shared.support.security.dto;

import java.io.Serializable;
import java.security.Principal;
import java.util.Collection;
import org.springframework.security.core.GrantedAuthority;

/** Authenticated Loft caller; the id is the identity UserId value, never the provider subject. */
public interface UserPrincipal extends Principal, Serializable {
    String getUserId();

    Collection<? extends GrantedAuthority> getAuthorities();

    @Override
    default String getName() {
        return getUserId();
    }
}
