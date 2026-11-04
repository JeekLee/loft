package dev.jeeklee.loft.identity.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** {@code PUT /api/me/nickname} body. The name rules are checked by the use case (IDN-001/IDN-002), not here. */
@Schema(name = "NicknameRequest")
public record NicknameRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Wanted name, 2-12 characters (Hangul syllables, Latin letters, digits, '_',"
                        + " inner spaces). Normalized by the server (NFC, trimmed, runs of spaces collapsed).",
                example = "루나")
        @NotNull
        String name) {}
