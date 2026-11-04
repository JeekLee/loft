package com.jeeklee.loft.moderation.api.request;

import com.jeeklee.loft.moderation.domain.model.ReportReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/** {@code POST /api/reports} body. Detail rules are the use case's (MOD-005, MOD-006), not checked here. */
@Schema(name = "ReportRequest")
public record ReportRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The reported user's id (UUID string)")
        @NotNull
        String targetUserId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "HARASSMENT (괴롭힘·욕설), SEXUAL (성적인 내용), SPAM (스팸·광고), OTHER (기타: detail required)")
        @NotNull
        ReportReason reason,

        @Schema(
                types = {"string", "null"},
                description = "What happened, at most 500 characters; trimmed, blank = none. Required for OTHER.")
        @Nullable
        String detail) {}
