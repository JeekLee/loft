package com.jeeklee.loft.studio.domain.model.studio;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public enum StudioDesign {
    DEFAULT,
    LISTENING,
    RECORDING,
    VINYL,
    LIVE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String mapId() {
        return this == DEFAULT ? "studio" : "studio-" + id();
    }

    public static StudioDesign fromId(@Nullable String id) {
        try {
            return com.jeeklee.loft.shared.enums.EnumValues.of(StudioDesign.class, id, StudioDesign::id, false);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_DESIGN);
        }
    }

    public static StudioDesign of(@Nullable String value) {
        return fromId(value);
    }
}
