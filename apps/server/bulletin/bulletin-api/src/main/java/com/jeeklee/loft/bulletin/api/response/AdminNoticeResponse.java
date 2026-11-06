package com.jeeklee.loft.bulletin.api.response;

import com.jeeklee.loft.bulletin.application.service.NoticeAdminQueries.AdminNotice;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Schema(
        name = "AdminNotice",
        requiredProperties = {"id", "title", "body", "pinned", "author", "createdAt", "updatedAt"})
public record AdminNoticeResponse(
        String id,
        String title,
        String body,
        boolean pinned,
        @Nullable NoticeAuthorResponse author,
        Instant createdAt,
        Instant updatedAt) {
    public static AdminNoticeResponse of(AdminNotice row) {
        var n = row.notice();
        var a = row.author();
        return new AdminNoticeResponse(
                n.id(),
                n.title(),
                n.body(),
                n.pinned(),
                a == null ? null : new NoticeAuthorResponse(a.name(), a.tag()),
                n.createdAt(),
                n.updatedAt());
    }
}
