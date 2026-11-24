package com.jeeklee.loft.playback.infrastructure.config;

import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.infrastructure.external.soundcloud.OEmbedSoundCloudMetadata;
import com.jeeklee.loft.playback.infrastructure.external.soundcloud.SoundCloudHttp;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SoundCloudProperties.class)
class SoundCloudConfig {
    @Bean
    SoundCloudMetadata soundCloudMetadata(SoundCloudProperties properties) {
        return new OEmbedSoundCloudMetadata(
                new SoundCloudHttp(properties.timeout()), properties.oembedUrl(), properties.shortUrl());
    }
}
