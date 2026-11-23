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
        for (StudioDesign design : values()) if (design.id().equals(id)) return design;
        throw ExceptionCreator.create(StudioErrorCode.INVALID_DESIGN);
    }
}
