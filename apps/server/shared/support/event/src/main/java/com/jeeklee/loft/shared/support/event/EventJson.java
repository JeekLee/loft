package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.RecordComponent;

public final class EventJson {
    private final ObjectMapper mapper;

    public EventJson(ObjectMapper objectMapper) {
        mapper = objectMapper
                .copy()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        mapper.coercionConfigFor(com.fasterxml.jackson.databind.type.LogicalType.Textual)
                .setCoercion(
                        com.fasterxml.jackson.databind.cfg.CoercionInputShape.Integer,
                        com.fasterxml.jackson.databind.cfg.CoercionAction.Fail)
                .setCoercion(
                        com.fasterxml.jackson.databind.cfg.CoercionInputShape.Float,
                        com.fasterxml.jackson.databind.cfg.CoercionAction.Fail)
                .setCoercion(
                        com.fasterxml.jackson.databind.cfg.CoercionInputShape.Boolean,
                        com.fasterxml.jackson.databind.cfg.CoercionAction.Fail);
        for (var type : java.util.List.of(
                com.fasterxml.jackson.databind.type.LogicalType.Integer,
                com.fasterxml.jackson.databind.type.LogicalType.Float,
                com.fasterxml.jackson.databind.type.LogicalType.Boolean))
            mapper.coercionConfigFor(type)
                    .setCoercion(
                            com.fasterxml.jackson.databind.cfg.CoercionInputShape.String,
                            com.fasterxml.jackson.databind.cfg.CoercionAction.Fail);
        mapper.coercionConfigFor(com.fasterxml.jackson.databind.type.LogicalType.Boolean)
                .setCoercion(
                        com.fasterxml.jackson.databind.cfg.CoercionInputShape.Integer,
                        com.fasterxml.jackson.databind.cfg.CoercionAction.Fail)
                .setCoercion(
                        com.fasterxml.jackson.databind.cfg.CoercionInputShape.Float,
                        com.fasterxml.jackson.databind.cfg.CoercionAction.Fail);
    }

    public Object decode(JsonNode payload, Class<?> record) {
        if (!payload.isObject() || !record.isRecord()) throw new IllegalArgumentException("Expected object and record");
        validateRecord(payload, record);
        try {
            return mapper.treeToValue(payload, record);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid event payload", e);
        }
    }

    private static void validateRecord(JsonNode payload, Class<?> record) {
        if (!payload.isObject()) throw new IllegalArgumentException("Expected record object");
        for (RecordComponent field : record.getRecordComponents()) {
            // Nullable reference fields explicitly opt into additive/optional evolution.
            boolean nullable = java.util.Arrays.stream(field.getAnnotatedType().getAnnotations())
                    .anyMatch(a -> a.annotationType().getName().equals("org.jspecify.annotations.Nullable"));
            if (!nullable
                    && (!payload.has(field.getName())
                            || payload.get(field.getName()).isNull())) {
                throw new IllegalArgumentException("Missing required event field: " + field.getName());
            }
            JsonNode node = payload.get(field.getName());
            if (node != null) validateNested(node, field.getAnnotatedType());
        }
    }

    private static void validateNested(JsonNode node, java.lang.reflect.AnnotatedType annotated) {
        if (node.isNull()) {
            if (java.util.Arrays.stream(annotated.getAnnotations())
                    .noneMatch(a -> a.annotationType().getName().equals("org.jspecify.annotations.Nullable")))
                throw new IllegalArgumentException("Null required event value");
            return;
        }
        if (annotated.getType() instanceof Class<?> clazz) {
            if (clazz.isRecord()) validateRecord(node, clazz);
            else if (clazz.isArray()) {
                if (!node.isArray()) throw new IllegalArgumentException("Expected array");
                var array = (java.lang.reflect.AnnotatedArrayType) annotated;
                for (JsonNode element : node) validateNested(element, array.getAnnotatedGenericComponentType());
            }
        } else if (annotated.getType() instanceof java.lang.reflect.ParameterizedType generic
                && generic.getRawType() instanceof Class<?> raw
                && java.util.Collection.class.isAssignableFrom(raw)) {
            if (!node.isArray()) throw new IllegalArgumentException("Expected collection");
            var collection = (java.lang.reflect.AnnotatedParameterizedType) annotated;
            for (JsonNode element : node) validateNested(element, collection.getAnnotatedActualTypeArguments()[0]);
        } else if (annotated.getType() instanceof java.lang.reflect.ParameterizedType generic
                && generic.getRawType() instanceof Class<?> raw
                && java.util.Map.class.isAssignableFrom(raw)) {
            if (!node.isObject()) throw new IllegalArgumentException("Expected map object");
            var map = (java.lang.reflect.AnnotatedParameterizedType) annotated;
            for (JsonNode value : node) validateNested(value, map.getAnnotatedActualTypeArguments()[1]);
        }
    }

    public JsonNode read(String json) {
        try {
            return mapper.readTree(json);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid event JSON", e);
        }
    }
}
