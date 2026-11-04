package com.jeeklee.loft.studio.api.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * {@code GET /api/me/studio} ({@code MyStudioState} in the web). {@code studio} and {@code application} are
 * required and nullable (never both set); springdoc cannot say "a $ref or null", so {@code StudioApiGroupConfig}
 * rewrites them to {@code oneOf: [<schema>, null]}.
 */
@Schema(name = "MyStudioState")
public record MyStudioStateResponse(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "The viewer's active studio, or null")
        @Nullable
        MyStudioResponse studio,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "The viewer's pending application, or null")
        @Nullable
        MyStudioApplicationResponse application,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Unacknowledged notices, oldest first")
        List<StudioNoticeResponse> notices) {}
