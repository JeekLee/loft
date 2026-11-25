package com.jeeklee.archfixture.security;

import org.springframework.web.bind.annotation.RestController;

/** Same mapping as GuardedController, with the guard removed: the red fixture. */
@RestController
public class UnguardedController implements AdminApi {
    public String endpoint() {
        return "must be rejected";
    }
}
