package com.jeeklee.loft.studio.api.config;

import com.jeeklee.loft.studio.api.request.StudioEventRequests;
import io.swagger.v3.oas.models.media.Schema;
import java.math.BigDecimal;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI 3.1: distinguish present nulls from fields omitted in public views. */
@Configuration(proxyBeanMethods = false)
public class StudioEventApiGroupConfig {
    @Bean
    OpenApiCustomizer studioEventSchemas() {
        return api -> {
            if (api.getComponents() == null || api.getComponents().getSchemas() == null) return;
            Map<String, Schema> schemas = api.getComponents().getSchemas();
            if (!schemas.containsKey("GatheringForm"))
                schemas.putAll(io.swagger.v3.core.converter.ModelConverters.getInstance()
                        .read(StudioEventRequests.Form.class));
            required(
                    schemas.get("GatheringItem"),
                    "id",
                    "venue",
                    "ownerIsFriend",
                    "kind",
                    "title",
                    "description",
                    "startsAt",
                    "endsAt",
                    "scheduledEndsAt",
                    "state",
                    "cancelReason",
                    "version");
            required(schemas.get("VenueItem"), "kind", "studioId", "studioKind", "floor", "slot", "name");
            required(schemas.get("GatheringPage"), "items", "serverNow", "nextChangeAt");
            required(schemas.get("AdminGatheringVenues"), "items", "serverNow", "nextChangeAt");
            required(schemas.get("GatheringCreated"), "gathering", "invitedCount");
            required(schemas.get("GatheringTakenDown"), "id", "state", "takenDown");
            required(schemas.get("VenueCount"), "venue", "liveCount", "scheduledCount");
            required(schemas.get("GatheringForm"), "title", "kind", "description", "date", "start", "end");
            required(schemas.get("GatheringVersion"), "version");
            var venue = schemas.get("VenueItem");
            if (venue != null) {
                venue.addProperty("kind", new Schema<String>().type("string")._enum(List.of("STUDIO")));
                venue.addProperty(
                        "studioKind", new Schema<String>().type("string")._enum(List.of("ALLOCATED", "PUBLIC")));
            }
            var tombstone = schemas.get("GatheringTakenDown");
            if (tombstone != null) {
                tombstone.addProperty(
                        "state", new Schema<String>().type("string")._enum(List.of("CANCELLED")));
                tombstone.addProperty(
                        "takenDown", new Schema<Boolean>().type("boolean")._enum(List.of(true)));
            }
            nullable(schemas.get("GatheringItem"), "cancelReason");
            nullable(schemas.get("GatheringPage"), "nextChangeAt");
            nullable(schemas.get("AdminGatheringVenues"), "nextChangeAt");
            for (String field : List.of("studioId", "studioKind", "floor", "slot", "name"))
                nullable(schemas.get("VenueItem"), field);
            var form = schemas.get("GatheringForm");
            if (form != null && form.getProperties() != null) {
                form.addProperty(
                        "kind",
                        new Schema<String>()
                                .type("string")
                                ._enum(List.of("PERFORMANCE", "LISTENING", "JAM", "MEETUP")));
                property(form, "title").minLength(1).maxLength(40);
                property(form, "description").maxLength(300);
                property(form, "date").format("date");
                property(form, "start").pattern("^(?:[01][0-9]|2[0-3]):[0-5][0-9]$");
                property(form, "end").pattern("^(?:(?:[01][0-9]|2[0-3]):[0-5][0-9]|24:00)$");
                property(form, "clientId")
                        .format("uuid")
                        .description("Required for create; retries return the stored gathering");
                property(form, "version").minimum(BigDecimal.ZERO).description("Required for edit; ignored for create");
                var createRequired = new ArrayList<>(Objects.requireNonNull(form.getRequired()));
                createRequired.add("clientId");
                var editRequired = new ArrayList<>(Objects.requireNonNull(form.getRequired()));
                editRequired.add("version");
                api.getComponents()
                        .addSchemas(
                                "CreateGatheringRequest",
                                new Schema<>()
                                        .type("object")
                                        .properties(new LinkedHashMap<>(form.getProperties()))
                                        .required(createRequired));
                api.getComponents()
                        .addSchemas(
                                "EditGatheringRequest",
                                new Schema<>()
                                        .type("object")
                                        .properties(new LinkedHashMap<>(form.getProperties()))
                                        .required(editRequired));
            }
        };
    }

    private static Schema<?> property(Schema<?> owner, String key) {
        return Objects.requireNonNull(owner.getProperties().get(key));
    }

    private static void required(@Nullable Schema<?> owner, String... fields) {
        if (owner != null) owner.setRequired(List.of(fields));
    }

    private static void nullable(@Nullable Schema<?> owner, String field) {
        if (owner == null || owner.getProperties() == null) return;
        var current = owner.getProperties().get(field);
        if (current != null)
            owner.addProperty(field, new Schema<>().oneOf(List.of(current, new Schema<>().types(Set.of("null")))));
    }
}
