package com.jeeklee.loft.bulletin.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
        name = "NoticeAuthor",
        requiredProperties = {"name", "tag"})
public record NoticeAuthorResponse(String name, String tag) {}
