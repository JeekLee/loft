package com.jeeklee.loft.studio.api;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The studio BC's OpenAPI corrections ({@code <Bc>ApiGroupConfig}, ADR-0011; one document, no group). springdoc
 * writes a required, nullable object property as {@code {type: null, $ref}}, which says "always null"; this rewrites
 * {@code MyStudioState.studio}, {@code MyStudioState.application}, {@code AdminStudio.owner} and
 * {@code StudioInfo.owner} to {@code oneOf: [<schema>, null]}, as {@code IdentityApiGroupConfig} does for the viewer.
 */
@Configuration(proxyBeanMethods = false)
@StudioFeature
public class StudioApiGroupConfig {

    @Bean
    OpenApiCustomizer studioNullableRefs() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            nullableRef(schemas.get("MyStudioState"), "studio", "MyStudio");
            nullableRef(schemas.get("MyStudioState"), "application", "MyStudioApplication");
            nullableRef(schemas.get("AdminStudio"), "owner", "StudioUserRef");
            nullableRef(schemas.get("StudioInfo"), "owner", "StudioOwner");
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
