package com.jeeklee.loft.moderation.infrastructure.mapper;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.infrastructure.entity.ReportJpaEntity;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * {@link Report} ↔ {@link ReportJpaEntity}. The context column is a small, versionless JSON object (absent keys =
 * null): {@code {"targetNickname":"밥#0002","capturedAt":"2026-...Z","floorId":"2","reporterPosition":{"x":..,"y":..},
 * "targetPosition":{...}}}. Unknown keys are ignored when read, so a later field does not break old rows or old code.
 */
public final class ReportEntityMapper {

    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private ReportEntityMapper() {}

    public static ReportJpaEntity toEntity(Report report) {
        return new ReportJpaEntity(
                report.id().uuid(),
                report.reporter().uuid(),
                report.target().uuid(),
                report.reason(),
                report.detail().orElse(null),
                write(report.context()),
                report.createdAt(),
                report.subject());
    }

    public static Report toDomain(ReportJpaEntity row) {
        return new Report(
                ReportId.of(row.id()),
                MemberId.of(row.reporterId()),
                MemberId.of(row.targetId()),
                row.reason(),
                java.util.Optional.ofNullable(row.detail()),
                read(row.context()),
                row.createdAt(),
                row.subject());
    }

    static String write(ReportContext context) {
        try {
            return JSON.writeValueAsString(new ContextJson(
                    context.targetNickname(),
                    context.capturedAt().toString(),
                    context.floorId(),
                    PositionJson.of(context.reporterPosition()),
                    PositionJson.of(context.targetPosition())));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Report context not serializable", e);
        }
    }

    static ReportContext read(String json) {
        try {
            ContextJson stored = JSON.readValue(json, ContextJson.class);
            return new ReportContext(
                    stored.targetNickname(),
                    Instant.parse(stored.capturedAt()),
                    stored.floorId(),
                    PositionJson.toDomain(stored.reporterPosition()),
                    PositionJson.toDomain(stored.targetPosition()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored report context is not valid JSON", e);
        }
    }

    /** Stored shape of {@link ReportContext}. */
    public record ContextJson(
            @Nullable String targetNickname,
            String capturedAt,
            @Nullable String floorId,
            @Nullable PositionJson reporterPosition,
            @Nullable PositionJson targetPosition) {}

    public record PositionJson(double x, double y) {

        static @Nullable PositionJson of(@Nullable ContextPosition position) {
            return position == null ? null : new PositionJson(position.x(), position.y());
        }

        static @Nullable ContextPosition toDomain(@Nullable PositionJson position) {
            return position == null ? null : new ContextPosition(position.x(), position.y());
        }
    }
}
