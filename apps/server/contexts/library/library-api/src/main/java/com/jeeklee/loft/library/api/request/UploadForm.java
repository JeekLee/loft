package com.jeeklee.loft.library.api.request;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The multipart form of {@code POST /api/uploads}, for the API description only (the controller binds the parts and
 * fields one by one). Text fields are sent like a browser's FormData sends them (UTF-8, no content type).
 */
@Schema(
        name = "UploadForm",
        requiredProperties = {"file"})
public record UploadForm(
        @Schema(type = "string", format = "binary", description = "The mp3 (at most 20 MB)")
        String file,

        @Schema(description = "Title, 1-100 characters; default from the tags or the file name")
        String title,

        @Schema(type = "string", format = "binary", description = "Cover image: jpg, png or webp, at most 2 MB")
        String cover) {}
