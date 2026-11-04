package com.jeeklee.loft.upload.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.upload.api.request.UploadForm;
import com.jeeklee.loft.upload.api.request.UploadPatchRequest;
import com.jeeklee.loft.upload.api.response.MyUploadsResponse;
import com.jeeklee.loft.upload.api.response.UploadLyricsResponse;
import com.jeeklee.loft.upload.api.response.UploadResponse;
import com.jeeklee.loft.upload.domain.model.LyricsKind;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

/**
 * My mp3 uploads (M5 P2): at most 20 MB each, 200 MB per person (mp3s and covers together). Needs a login and
 * finished onboarding (others: 403 {@code IDN-004}); writes also need the CSRF header. Someone else's upload is
 * {@code 404 UPL-004}, the same as one that does not exist.
 */
@Tag(name = "uploads", description = "The logged-in user's mp3 uploads")
@SecurityRequirement(name = "session")
public interface UploadApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @PostMapping(
            path = "/api/uploads",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "upload", permits = 10, windowSeconds = 3600)
    @Operation(
            operationId = "createUpload",
            summary = "Upload an mp3",
            description = "The title defaults to the ID3 title (\"artist - title\" when both are set), else the file "
                    + "name without its extension. The cover defaults to the ID3 picture when it is a jpg/png/webp of "
                    + "at most 2 MB.",
            security = @SecurityRequirement(name = "session"),
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content =
                                    @Content(
                                            mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                                            schema = @Schema(implementation = UploadForm.class))))
    @ApiResponse(responseCode = "201", description = "Stored")
    @ApiResponse(
            responseCode = "400",
            description = "UPL-001: not an mp3; UPL-005: bad lyrics; UPL-006: bad title; UPL-007: bad cover; "
                    + "COM-400: no file part or a bad lyricsKind",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "UPL-003: the 200 MB quota would be exceeded",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "413",
            description = "UPL-002: the mp3 is over 20 MB; COM-413: the request is over the server's multipart limit "
                    + "(21 MB per file, 24 MB in all)",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "503",
            description = "UPL-008: storage unavailable, try again",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<UploadResponse> createUpload(
            @Parameter(hidden = true) Principal principal,
            @Parameter(hidden = true) @RequestPart("file") MultipartFile file,
            @Parameter(hidden = true) @RequestParam(name = "title", required = false) @Nullable String title,
            @Parameter(hidden = true) @RequestParam(name = "lyrics", required = false) @Nullable String lyrics,
            @Parameter(hidden = true) @RequestParam(name = "lyricsKind", required = false) @Nullable
                    LyricsKind lyricsKind,
            @Parameter(hidden = true) @RequestPart(name = "cover", required = false) @Nullable MultipartFile cover);

    @GetMapping(path = "/api/me/uploads", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "listMyUploads", summary = "My uploads, newest first, with my storage use")
    @ApiResponse(responseCode = "200", description = "My uploads")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "503",
            description = "UPL-008: storage unavailable (cover URLs), try again",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    MyUploadsResponse listMyUploads(@Parameter(hidden = true) Principal principal);

    @PatchMapping(
            path = "/api/uploads/{id}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "upload-edit", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "updateUpload",
            summary = "Change the title and/or lyrics of my upload",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(
            responseCode = "400",
            description = "UPL-005: bad lyrics; UPL-006: bad title; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "UPL-004: no such upload of mine",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    UploadResponse updateUpload(
            @Parameter(hidden = true) Principal principal,
            @PathVariable("id") String id,
            @RequestBody UploadPatchRequest request);

    @PutMapping(
            path = "/api/uploads/{id}/cover",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "upload-edit", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "replaceUploadCover",
            summary = "Set or replace the cover of my upload",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(
            responseCode = "400",
            description = "UPL-007: not a jpg/png/webp of at most 2 MB; COM-400: no cover part",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "UPL-004: no such upload of mine",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "UPL-003: the 200 MB quota would be exceeded",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "503",
            description = "UPL-008: storage unavailable, try again",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    UploadResponse replaceUploadCover(
            @Parameter(hidden = true) Principal principal,
            @PathVariable("id") String id,
            @Parameter(description = "jpg, png or webp, at most 2 MB") @RequestPart("cover") MultipartFile cover);

    @DeleteMapping("/api/uploads/{id}")
    @RateLimited(key = "upload-edit", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "deleteUpload",
            summary = "Delete my upload",
            description = "Removes the file and its cover; queue items that play it are removed too.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "UPL-004: no such upload of mine",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> deleteUpload(@Parameter(hidden = true) Principal principal, @PathVariable("id") String id);

    @GetMapping(path = "/api/uploads/{id}/lyrics", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getUploadLyrics", summary = "The lyrics of my upload")
    @ApiResponse(responseCode = "200", description = "The lyrics")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "UPL-004: no such upload of mine",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    UploadLyricsResponse getUploadLyrics(@Parameter(hidden = true) Principal principal, @PathVariable("id") String id);
}
