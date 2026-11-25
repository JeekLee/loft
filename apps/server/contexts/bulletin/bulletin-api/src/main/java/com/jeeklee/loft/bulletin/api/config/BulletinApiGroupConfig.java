package com.jeeklee.loft.bulletin.api.config;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class BulletinApiGroupConfig {
    @Bean
    OpenApiCustomizer bulletinNullableAuthor() {
        return api -> {
            if (api.getComponents() == null || api.getComponents().getSchemas() == null) return;
            Schema<?> notice = api.getComponents().getSchemas().get("AdminNotice");
            if (notice != null)
                notice.addProperty(
                        "author",
                        new Schema<>()
                                .oneOf(List.of(
                                        new Schema<>().$ref("#/components/schemas/NoticeAuthor"),
                                        new Schema<>().types(Set.of("null")))));
        };
    }
}
