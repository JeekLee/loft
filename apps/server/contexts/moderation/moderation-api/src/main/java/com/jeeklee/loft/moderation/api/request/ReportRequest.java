package com.jeeklee.loft.moderation.api.request;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.jeeklee.loft.moderation.api.config.EnumOrdinalStringDeserializer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/** {@code POST /api/reports} body. Detail rules are the use case's (MOD-005, MOD-006), not checked here. */
@Schema(name = "ReportRequest")
public record ReportRequest(
        @Schema(
                types = {"string", "null"},
                description = "Member target; exactly one of targetUserId or subject is required")
        @Nullable
        String targetUserId,

        @Valid @Nullable ReportSubjectRequest subject,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "HARASSMENT (괴롭힘·욕설), SEXUAL (성적인 내용), SPAM (스팸·광고), OTHER (기타: detail required)",
                allowableValues = {"HARASSMENT", "SEXUAL", "SPAM", "OTHER"})
        @NotNull
        @JsonDeserialize(using = EnumOrdinalStringDeserializer.class)
        String reason,

        @Schema(
                types = {"string", "null"},
                description = "What happened, at most 500 characters; trimmed, blank = none. Required for OTHER.")
        @Nullable
        String detail) {}
