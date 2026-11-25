package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import lombok.NonNull;

/**
 * Keyset position in the newest-first report list: the last report a page returned. Opaque to clients (base64url of
 * {@code <createdAt>|<id>}).
 */
public record ReportCursor(
        @NonNull Instant createdAt, @NonNull ReportId id) {

    public static ReportCursor after(Report report) {
        return new ReportCursor(report.createdAt(), report.id());
    }

    public String encode() {
        String raw = createdAt + "|" + id.value();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Parses a cursor a page handed out.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-007} for anything else
     */
    public static ReportCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int bar = raw.indexOf('|');
            if (bar < 0) {
                throw ExceptionCreator.create(ModerationErrorCode.INVALID_CURSOR);
            }
            return new ReportCursor(Instant.parse(raw.substring(0, bar)), new ReportId(raw.substring(bar + 1)));
        } catch (IllegalArgumentException | DateTimeException e) {
            throw ExceptionCreator.create(ModerationErrorCode.INVALID_CURSOR, e);
        }
    }
}
