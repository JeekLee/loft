package com.jeeklee.loft.shared.support.security.spi;

import com.jeeklee.loft.shared.support.security.enums.Authority;

/** Account authority recheck; implementations must consult current state rather than the session snapshot. */
public interface AuthorityVerifier {
    boolean hasAuthority(String userId, Authority authority);
}
