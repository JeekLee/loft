package com.jeeklee.loft.identity.infrastructure.config;

import com.jeeklee.loft.identity.infrastructure.external.avatar.*;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class AvatarCatalogBeans {
    @org.springframework.context.annotation.Bean
    ManifestAvatarCatalog.CatalogData avatarCatalogData() {
        return ManifestAvatarCatalog.readData();
    }
}
