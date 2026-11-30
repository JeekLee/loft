package com.jeeklee.loft.shared.support.security.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Authority {
    USER("ROLE_USER"),
    TEMP("ROLE_TEMP"),
    ADMIN("ROLE_ADMIN");

    private final String role;
}
