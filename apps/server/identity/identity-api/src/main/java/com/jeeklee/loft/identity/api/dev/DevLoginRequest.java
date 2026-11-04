package com.jeeklee.loft.identity.api.dev;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/dev/login} body: the account to act as, and optionally a nickname to finish onboarding. With a
 * {@code name}, the manifest's default avatar is set too (both onboarding steps) unless {@code avatar} is
 * {@code false}, which leaves the avatar step open.
 */
public record DevLoginRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @Nullable String name,
        @Nullable Boolean avatar) {}
