package com.jeeklee.loft.bulletin.api.response;

import com.jeeklee.loft.bulletin.application.service.NoticeView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(
        name = "Notice",
        requiredProperties = {"id", "title", "body", "pinned", "createdAt", "updatedAt"})
public record NoticeResponse(
        String id, String title, String body, boolean pinned, Instant createdAt, Instant updatedAt) {
    public static NoticeResponse of(NoticeView n) {
        return new NoticeResponse(n.id(), n.title(), n.body(), n.pinned(), n.createdAt(), n.updatedAt());
    }
}
