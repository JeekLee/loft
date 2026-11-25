package com.jeeklee.loft.studio.application.dto;

import org.jspecify.annotations.Nullable;

public record MyStudioData(
        @Nullable StudioData studio, @Nullable StudioApplicationData pendingApplication) {
    public static MyStudioData of(MyStudio m) {
        return new MyStudioData(
                m.studio() == null ? null : StudioData.of(m.studio()),
                m.pendingApplication() == null ? null : StudioApplicationData.of(m.pendingApplication()));
    }
}
