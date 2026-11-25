package com.jeeklee.loft.shared.enums;

import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Framework-free enum conversion with explicit wire coercion policy. */
public final class EnumValues {
    private EnumValues() {}

    public static <E extends Enum<E>> E of(Class<E> type, String value) {
        return of(type, value, Enum::name, false);
    }

    public static <E extends Enum<E>> E of(
            Class<E> type, @Nullable String value, Function<E, String> wireName, boolean jacksonCoercion) {
        if (value == null) throw new IllegalArgumentException("Missing " + type.getSimpleName());
        String name = jacksonCoercion ? value.trim() : value;
        for (E item : type.getEnumConstants()) if (wireName.apply(item).equals(name)) return item;
        if (jacksonCoercion) {
            try {
                int index = Integer.parseInt(name);
                E[] items = type.getEnumConstants();
                // Jackson accepts canonical quoted ordinals; the JSON adapter canonicalizes integer tokens.
                if (index >= 0
                        && index < items.length
                        && Integer.toString(index).equals(name)) return items[index];
            } catch (NumberFormatException ignored) {
            }
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + value);
    }
}
