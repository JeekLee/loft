package com.jeeklee.loft.social.api.config;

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
public class SocialApiGroupConfig {

    @Bean
    OpenApiCustomizer socialNullableRefs() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            nullableRef(schemas.get("ConversationSummary"), "lastMessage", "ConversationLastMessage");
            nullableRef(schemas.get("ConversationWithUser"), "conversation", "ConversationSummary");
            nullableRef(schemas.get("Friend"), "studio", "FriendOwnedStudio");
            nullableRef(schemas.get("FriendPresence"), "floor", "FriendPresenceFloor");
            nullableRef(schemas.get("FriendPresence"), "studio", "FriendPresenceStudio");
            nullableRef(schemas.get("FriendPresence"), "performing", "FriendPerforming");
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
