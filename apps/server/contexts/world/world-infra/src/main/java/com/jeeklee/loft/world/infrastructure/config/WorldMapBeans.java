package com.jeeklee.loft.world.infrastructure.config;

import com.jeeklee.loft.world.infrastructure.external.map.*;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class WorldMapBeans {
    @org.springframework.context.annotation.Bean
    ClassLoader worldMapResources() {
        return TiledFloorMaps.class.getClassLoader();
    }
}
