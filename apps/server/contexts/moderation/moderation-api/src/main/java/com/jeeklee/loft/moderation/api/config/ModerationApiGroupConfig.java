package com.jeeklee.loft.moderation.api.config;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Moderation's OpenAPI corrections ({@code <Bc>ApiGroupConfig}, ADR-0011): the report context's positions and the admin
 * subject's message snapshot (M22) are an object or null, which springdoc cannot express for a referenced schema.
 */
@Configuration(proxyBeanMethods = false)
public class ModerationApiGroupConfig {

    @Bean
    OpenApiCustomizer moderationNullableRefs() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Schema<?> context = openApi.getComponents().getSchemas().get("ReportContext");
            if (context != null && context.getProperties() != null) {
                nullableRef(context, "reporterPosition", "ReportContextPosition");
                nullableRef(context, "targetPosition", "ReportContextPosition");
            }
            Schema<?> subject = openApi.getComponents().getSchemas().get("AdminReportSubject");
            if (subject != null && subject.getProperties() != null) {
                nullableRef(subject, "message", "AdminReportMessage");
            }
        };
    }

    private static void nullableRef(Schema<?> owner, String property, String schemaName) {
        Schema<?> current = owner.getProperties().get(property);
        owner.addProperty(
                property,
                new Schema<>()
                        .description(current == null ? null : current.getDescription())
                        .oneOf(List.of(
                                new Schema<>().$ref("#/components/schemas/" + schemaName),
                                new Schema<>().types(Set.of("null")))));
    }
}
