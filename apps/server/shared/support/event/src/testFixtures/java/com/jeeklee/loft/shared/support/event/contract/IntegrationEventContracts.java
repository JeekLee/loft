package com.jeeklee.loft.shared.support.event.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.EventJson;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/** Test-only producer manifests avoid production cross-context Java dependencies. Samples must be synthetic. */
public final class IntegrationEventContracts {
    private IntegrationEventContracts() {}

    public record Producer(String name, int version, Class<?> record, Object sample) {}

    public record Consumer(String name, int version, Class<?> record) {}

    public static void check(ObjectMapper mapper, Collection<Producer> producers, Collection<Consumer> consumers) {
        Map<String, Producer> catalog = new HashMap<>();
        for (Producer producer : producers) {
            if (!producer.record().isRecord() || !producer.record().isInstance(producer.sample()))
                fail("Producer must supply its record sample");
            if (catalog.putIfAbsent(key(producer.name(), producer.version()), producer) != null)
                fail("Duplicate producer schema");
        }
        EventJson codec = new EventJson(mapper);
        for (Consumer consumer : consumers) {
            Producer producer = catalog.get(key(consumer.name(), consumer.version()));
            if (producer == null) {
                fail("Missing producer: " + consumer.name());
                continue;
            }
            compatible(mapper, producer.record(), consumer.record(), consumer.name());
            JsonNode payload = mapper.valueToTree(producer.sample());
            codec.decode(payload, consumer.record());
        }
    }

    private static String key(String name, int version) {
        return name + ":" + version;
    }

    private static void compatible(ObjectMapper mapper, Type producer, Type consumer, String path) {
        if (producer instanceof ParameterizedType p && consumer instanceof ParameterizedType c) {
            if (!p.getRawType().equals(c.getRawType())) fail("Collection type mismatch at " + path);
            Type[] pa = p.getActualTypeArguments();
            Type[] ca = c.getActualTypeArguments();
            for (int i = 0; i < pa.length; i++) compatible(mapper, pa[i], ca[i], path + "[]");
            return;
        }
        if (!(producer instanceof Class<?> p) || !(consumer instanceof Class<?> c)) {
            fail("Unsupported generic schema at " + path);
            return;
        }
        if (p.isArray() && c.isArray()) {
            compatible(mapper, p.componentType(), c.componentType(), path + "[]");
            return;
        }
        if (p.isRecord() && c.isRecord()) {
            Map<String, RecordComponent> fields = new HashMap<>();
            for (var field : p.getRecordComponents()) fields.put(field.getName(), field);
            for (var field : c.getRecordComponents()) {
                RecordComponent source = fields.get(field.getName());
                if (source == null) {
                    fail("Missing field at " + path + "." + field.getName());
                    continue;
                }
                nullableCompatible(source.getAnnotatedType(), field.getAnnotatedType(), path + "." + field.getName());
                compatible(mapper, source.getGenericType(), field.getGenericType(), path + "." + field.getName());
            }
        } else if (p.isEnum() && c.isEnum()) {
            var accepted = Arrays.stream(c.getEnumConstants())
                    .map(value -> mapper.<JsonNode>valueToTree(value))
                    .toList();
            for (Object value : p.getEnumConstants()) {
                JsonNode wire = mapper.valueToTree(value);
                if (!accepted.contains(wire)) fail("Enum mismatch at " + path);
                try {
                    mapper.treeToValue(wire, c);
                } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                    fail("Enum mismatch at " + path);
                }
            }
        } else if (!box(p).equals(box(c))) fail("Type mismatch at " + path);
    }

    private static void nullableCompatible(AnnotatedType producer, AnnotatedType consumer, String path) {
        boolean p = Arrays.stream(producer.getAnnotations())
                .anyMatch(a -> a.annotationType().getSimpleName().equals("Nullable"));
        boolean c = Arrays.stream(consumer.getAnnotations())
                .anyMatch(a -> a.annotationType().getSimpleName().equals("Nullable"));
        if (p && !c) fail("Nullable producer requires nullable consumer at " + path);
        if (producer instanceof java.lang.reflect.AnnotatedArrayType pa
                && consumer instanceof java.lang.reflect.AnnotatedArrayType ca)
            nullableCompatible(
                    pa.getAnnotatedGenericComponentType(), ca.getAnnotatedGenericComponentType(), path + "[]");
        if (producer instanceof java.lang.reflect.AnnotatedParameterizedType pa
                && consumer instanceof java.lang.reflect.AnnotatedParameterizedType ca) {
            for (int i = 0; i < pa.getAnnotatedActualTypeArguments().length; i++)
                nullableCompatible(
                        pa.getAnnotatedActualTypeArguments()[i], ca.getAnnotatedActualTypeArguments()[i], path + "[]");
        }
    }

    private static Class<?> box(Class<?> type) {
        if (type == long.class) return Long.class;
        if (type == int.class) return Integer.class;
        if (type == boolean.class) return Boolean.class;
        if (type == double.class) return Double.class;
        return type;
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }
}
