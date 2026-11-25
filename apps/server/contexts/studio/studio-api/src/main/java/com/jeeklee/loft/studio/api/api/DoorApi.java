package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.application.service.StudioDoorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "studio")
@SecurityRequirement(name = "session")
public interface DoorApi {
    /** Preserve integer-token coercion without accepting new quoted enum spellings. */
    final class EnumStringDeserializer extends com.fasterxml.jackson.databind.JsonDeserializer<String> {
        @Override
        public String deserialize(
                com.fasterxml.jackson.core.JsonParser parser,
                com.fasterxml.jackson.databind.DeserializationContext context)
                throws java.io.IOException {
            if (parser.hasToken(com.fasterxml.jackson.core.JsonToken.VALUE_NUMBER_INT))
                return parser.getBigIntegerValue().toString();
            return context.readValue(parser, String.class);
        }
    }

    record PlateRequest(
            @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = EnumStringDeserializer.class)
            @Nullable
            @Schema(allowableValues = {"VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"})
            String color) {}

    record IntroRequest(String intro) {}

    record PhotoVersion(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long version) {}

    @PutMapping(path = "/api/me/studio/door-photo", consumes = "image/png", produces = "application/json")
    @Operation(
            operationId = "putDoorPhoto",
            summary = "Upload the processed door PNG",
            description = "Raw image/png body; at most 64 KB, exactly " + StudioDoorService.PHOTO_SIZE + "×"
                    + StudioDoorService.PHOTO_SIZE
                    + " opaque RGB/RGBA pixels. Returns STU-016/017 (400) for invalid images. Six uploads per hour.")
    @RateLimited(key = "studio-door-photo-upload", permits = 6, windowSeconds = 3600)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")))
    PhotoVersion putDoorPhoto(
            @CurrentUserId String callerId,
            @io.swagger.v3.oas.annotations.Parameter(hidden = true) jakarta.servlet.http.HttpServletRequest request)
            throws java.io.IOException;

    @ApiResponse(responseCode = "204", description = "Photo removed")
    @DeleteMapping("/api/me/studio/door-photo")
    @Operation(operationId = "deleteDoorPhoto", summary = "Remove the owner's door photo")
    @RateLimited(key = "studio-door-photo-delete", permits = 30, windowSeconds = 60)
    ResponseEntity<Void> deleteDoorPhoto(@CurrentUserId String callerId);

    @PutMapping(path = "/api/me/studio/door-plate", produces = "application/json")
    @Operation(operationId = "putDoorPlate", summary = "Choose a plate color; null restores the slot default")
    @RateLimited(key = "studio-door-plate", permits = 30, windowSeconds = 60)
    MyStudioResponse putDoorPlate(@CurrentUserId String callerId, @RequestBody PlateRequest request);

    @PutMapping(path = "/api/me/studio/door-intro", produces = "application/json")
    @Operation(operationId = "putDoorIntro", summary = "Set the public door introduction (0–80 code points)")
    @RateLimited(key = "studio-door-intro", permits = 30, windowSeconds = 60)
    MyStudioResponse putDoorIntro(@CurrentUserId String callerId, @RequestBody IntroRequest request);

    @GetMapping(path = "/api/studios/{id}/door-photo", produces = "image/png")
    @Operation(
            operationId = "getDoorPhoto",
            summary = "Read the current door image",
            description =
                    "Session required. Matching version: private immutable cache for one year; absent or stale: 404.")
    @ApiResponse(
            responseCode = "200",
            description = "Current sanitized PNG",
            content = @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")))
    ResponseEntity<byte[]> getDoorPhoto(@PathVariable String id, @RequestParam("v") long version);

    @ApiResponse(responseCode = "204", description = "Photo removed")
    @DeleteMapping("/api/admin/studios/{id}/door-photo")
    @Operation(operationId = "adminDeleteDoorPhoto", summary = "Admin removes a current door photo (DB-backed ADMIN)")
    @RateLimited(key = "studio-admin-door-photo-delete", permits = 30, windowSeconds = 60)
    ResponseEntity<Void> adminDeleteDoorPhoto(@PathVariable String id);
}
