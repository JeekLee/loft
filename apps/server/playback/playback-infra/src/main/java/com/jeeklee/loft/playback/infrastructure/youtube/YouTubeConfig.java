package com.jeeklee.loft.playback.infrastructure.youtube;

import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import java.util.Objects;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the YouTube adapter: the Data API when a key is configured, oEmbed otherwise (ruling R10). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(YouTubeProperties.class)
class YouTubeConfig {

    @Bean
    YouTubeMetadata youTubeMetadata(YouTubeProperties properties) {
        YouTubeHttp http = new YouTubeHttp(properties.timeout());
        if (properties.hasApiKey()) {
            return new DataApiYouTubeMetadata(http, properties.apiUrl(), Objects.requireNonNull(properties.apiKey()));
        }
        return new OEmbedYouTubeMetadata(http, properties.oembedUrl());
    }
}
