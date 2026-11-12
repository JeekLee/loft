package com.jeeklee.loft.notification.api;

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
        description = "NTF-001 ids must contain 1..100 entries; NTF-002 invalid cursor or limit",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "401",
        description = "COM-401 authentication required",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "404",
        description = "Notifications disabled",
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
    @Operation(operationId = "getNotifications", summary = "My notifications from the last 30 days, newest first")
    @ApiResponse(responseCode = "200", description = "Inbox page and total unread count")
    NotificationResponses.Page list(
            @RequestParam(required = false) @Nullable String before,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
                    @RequestParam(required = false)
                    @Nullable
                    String limit);

    @PostMapping(value = "/read", consumes = "application/json")
    @Operation(
            operationId = "readNotifications",
            summary = "Mark my notifications read; foreign and unknown IDs are silently ignored")
    @ApiResponse(responseCode = "200", description = "Updated unread count")
    NotificationResponses.ReadResult read(@RequestBody ReadRequest body);
}
