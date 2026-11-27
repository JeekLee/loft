package com.jeeklee.loft.world.application.port;
/** Primitive read port for world-owned delivery configuration. */
public interface WorldDeliverySettings {
    int resyncDepth();

    int closeDepth();
}
