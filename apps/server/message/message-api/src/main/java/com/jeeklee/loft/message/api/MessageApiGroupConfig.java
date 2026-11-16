package com.jeeklee.loft.message.api;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Correct required nullable object references in the OpenAPI 3.1 document (see NotificationApiGroupConfig). */
@Configuration(proxyBeanMethods = false)
public class MessageApiGroupConfig {

    @Bean
    OpenApiCustomizer messageNullableRefs() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            nullableRef(schemas.get("ConversationSummary"), "lastMessage", "ConversationLastMessage");
            nullableRef(schemas.get("ConversationWithUser"), "conversation", "ConversationSummary");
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
