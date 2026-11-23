package com.jeeklee.loft.identity.api.security;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The first service admin: a Google login with this (verified) email becomes {@code ADMIN}. Bound from {@code
 * loft.identity.admin-bootstrap.email} (env {@code LOFT_ADMIN_BOOTSTRAP_EMAIL}); empty or absent means nobody.
 * The value lives only in {@code infra/.env.prod}, never in the repository.
 */
@ConfigurationProperties("loft.identity.admin-bootstrap")
public record AdminBootstrapProperties(@Nullable String email) {}
