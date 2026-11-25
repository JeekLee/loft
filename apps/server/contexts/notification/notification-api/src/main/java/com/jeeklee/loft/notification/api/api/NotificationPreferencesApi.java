package com.jeeklee.loft.notification.api.api;

import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Notifications")
@SecurityRequirement(name = "session")
@RequestMapping(value = "/api/me/notification-preferences", produces = "application/json")
@ApiResponse(
        responseCode = "401",
        description = "COM-401 authentication required",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
public interface NotificationPreferencesApi {
    @Schema(name = "NotificationPreferencesRequest")
    record UpdateRequest(
            // Nullable only so a missing value reaches NTF-003; the published contract is a required boolean.
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, implementation = Boolean.class, types = "boolean")
            @Nullable
            Boolean friendPerform) {}

    @GetMapping
    @Operation(operationId = "getNotificationPreferences", summary = "My notification settings (defaults when unset)")
    @ApiResponse(responseCode = "200", description = "Current settings")
    NotificationResponses.Preferences get(@CurrentUserId String callerId);

    @PutMapping(consumes = "application/json")
    @Operation(operationId = "updateNotificationPreferences", summary = "Switch friend studio perform alerts on or off")
    @ApiResponse(responseCode = "200", description = "Stored settings")
    @ApiResponse(
            responseCode = "400",
            description = "NTF-003 friendPerform must be a boolean",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    NotificationResponses.Preferences update(@CurrentUserId String callerId, @RequestBody UpdateRequest body);
}
