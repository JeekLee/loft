package com.jeeklee.loft.notification.api.api;

import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Notifications")
@SecurityRequirement(name = "session")
@RequestMapping(value = "/api/me/notifications", produces = "application/json")
@ApiResponse(
        responseCode = "400",
        description = "NTF-001 ids must contain 1..100 entries; NTF-002 invalid filter, cursor or limit",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "401",
        description = "COM-401 authentication required",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
public interface NotificationsApi {
    @Schema(name = "NotificationReadRequest")
    record ReadRequest(
            @ArraySchema(
                    minItems = 1,
                    maxItems = 100,
                    arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED),
                    schema = @Schema(type = "string"))
            @Nullable
            List<String> ids) {}

    @GetMapping
    @Operation(
            operationId = "getNotifications",
            summary = "My notifications from the last 30 days",
            description =
                    "Default: newest-first inbox pages. filter=unread-studio: oldest-first unread studio results, capped at 50, nextBefore null; before/limit forbidden.")
    @ApiResponse(responseCode = "200", description = "Inbox page and total unread count")
    NotificationResponses.Page list(
            @CurrentUserId String callerId,
            @RequestParam(required = false) @Nullable String before,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
                    @RequestParam(required = false)
                    @Nullable
                    String limit,
            @Parameter(
                            description = "Unread studio card feed; cannot combine with before or limit",
                            schema = @Schema(allowableValues = {"unread-studio"}))
                    @RequestParam(required = false)
                    @Nullable
                    String filter);

    @PostMapping(value = "/read", consumes = "application/json")
    @Operation(
            operationId = "readNotifications",
            summary = "Mark my notifications read; foreign and unknown IDs are silently ignored")
    @ApiResponse(responseCode = "200", description = "Updated unread count")
    NotificationResponses.ReadResult read(@CurrentUserId String callerId, @RequestBody ReadRequest body);
}
