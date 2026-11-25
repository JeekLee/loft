package com.jeeklee.archfixture.security;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/api/admin")
public interface AdminApi {
    @GetMapping("/fixture")
    String endpoint();
}
