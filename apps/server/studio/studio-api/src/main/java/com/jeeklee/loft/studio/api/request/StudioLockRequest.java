package com.jeeklee.loft.studio.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * {@code PUT /api/me/studio/lock} body. The password is stored only as a hash and never logged or returned:
 * {@link #toString()} hides it. The rule is checked by the use case (STU-011).
 */
@Schema(name = "StudioLockRequest")
public record StudioLockRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Password, 4-32 characters (not trimmed)",
                format = "password")
        @NotNull
        @Nullable
        String password) {

    @Override
    public String toString() {
        return "StudioLockRequest[password=****]";
    }
}
