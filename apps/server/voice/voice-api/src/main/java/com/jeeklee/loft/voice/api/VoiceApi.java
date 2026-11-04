package com.jeeklee.loft.voice.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.voice.api.response.VoiceTokenResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Voice (M3): a LiveKit join token for the building's room (Ruling R14). Needs the session cookie and the CSRF
 * header, and a finished onboarding. 10 calls per minute per user (Ruling R11). While {@code loft.features.voice}
 * is off the path does not exist (404 {@code COM-404}). {@link VoiceController} implements it. Error bodies are the common {@code
 * ErrorResponse} ({@code com.jeeklee.loft.api.config.OpenApiConfig} registers the schema).
 */
@Tag(name = "voice", description = "Proximity voice (LiveKit)")
@SecurityRequirement(name = "session")
public interface VoiceApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @PostMapping(path = "/api/voice/token", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "voice-token", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "createVoiceToken",
            summary = "A LiveKit join token for the building's voice room",
            description = "Room loft-<worldId>, identity = the user id, name = the nickname name. Grants: join,"
                    + " subscribe, publish the microphone only (no camera, screen or data). Who hears whom is"
                    + " enforced by the clients' subscription permissions from VoiceAudibleSet, not by the token."
                    + " Valid 10 minutes; ask again before each (re)connect.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "The token and the URL to connect to")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in, or the account no longer exists",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding is not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "429",
            description = "COM-429: more than 10 tokens in a minute; Retry-After says when to try again",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    VoiceTokenResponse createVoiceToken(@Parameter(hidden = true) Principal principal);
}
