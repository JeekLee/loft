package com.jeeklee.loft.identity.application.dto;

/** Fresh database identity snapshot used only at token issuance and refresh. */
public record AuthAccount(
        @lombok.NonNull String userId, @lombok.NonNull String role, long authVersion, boolean onboarded) {}
