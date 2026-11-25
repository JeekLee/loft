package com.jeeklee.archfixture.security;

import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequireAuthority(Authority.ADMIN)
public class GuardedController implements AdminApi {
    public String endpoint() {
        return "ok";
    }
}
