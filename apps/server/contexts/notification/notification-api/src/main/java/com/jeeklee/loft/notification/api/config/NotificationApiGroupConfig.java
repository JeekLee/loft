package com.jeeklee.loft.notification.api.config;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Correct required nullable object references in the OpenAPI 3.1 document (see StudioApiGroupConfig). */
@Configuration(proxyBeanMethods = false)
public class NotificationApiGroupConfig {

    @Bean
    OpenApiCustomizer notificationNullableRefs() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            nullableRef(schemas.get("NotificationItem"), "actor", "NotificationActor");
            nullableRef(schemas.get("NotificationItem"), "studio", "NotificationStudio");
            nullableRef(schemas.get("NotificationItem"), "friendRequest", "NotificationFriendRequest");
            nullableRef(schemas.get("NotificationItem"), "perform", "NotificationPerform");
            nullableRef(schemas.get("NotificationItem"), "message", "NotificationMessage");
        };
    }

    private static void nullableRef(@Nullable Schema<?> owner, String property, String schemaName) {
        if (owner == null || owner.getProperties() == null) {
            return;
        }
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
