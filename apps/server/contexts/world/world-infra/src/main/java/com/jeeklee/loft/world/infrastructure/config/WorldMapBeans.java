package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.infrastructure.external.map.*;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class WorldMapBeans {
    // Borrowed, not owned: without destroyMethod = "" Spring infers close() and shuts the application class loader
    // down on context close, which breaks startup-failure reporting from the packaged jar.
    @org.springframework.context.annotation.Bean(destroyMethod = "")
    ClassLoader worldMapResources() {
        return TiledFloorMaps.class.getClassLoader();
    }
}
