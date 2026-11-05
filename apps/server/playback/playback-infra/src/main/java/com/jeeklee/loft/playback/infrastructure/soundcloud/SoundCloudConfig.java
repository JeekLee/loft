package com.jeeklee.loft.playback.infrastructure.soundcloud;

import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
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
