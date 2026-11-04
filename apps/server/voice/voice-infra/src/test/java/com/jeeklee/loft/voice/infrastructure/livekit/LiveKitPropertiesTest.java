package com.jeeklee.loft.voice.infrastructure.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class LiveKitPropertiesTest {

    static final Duration TTL = Duration.ofMinutes(10);

    @Test
    void toStringMasksTheKeyAndTheSecret() {
        String text =
                new LiveKitProperties("wss://lk.example.test", null, "my-api-key", "my-api-secret", TTL).toString();

        assertThat(text)
                .doesNotContain("my-api-key")
                .doesNotContain("my-api-secret")
                .contains("wss://lk.example.test");
    }

    @Test
    void missingValuesNameThePropertyButNeverTheValue() {
        assertThatThrownBy(() -> new LiveKitProperties("", null, "k", "s", TTL))
                .hasMessageContaining("loft.voice.livekit.url");
        assertThatThrownBy(() -> new LiveKitProperties("ws://lk", null, " ", "my-api-secret", TTL))
                .hasMessageContaining("loft.voice.livekit.api-key")
                .hasMessageNotContaining("my-api-secret");
        assertThatThrownBy(() -> new LiveKitProperties("ws://lk", null, "my-api-key", "", TTL))
                .hasMessageContaining("loft.voice.livekit.api-secret")
                .hasMessageNotContaining("my-api-key");
    }

    @Test
    void theClientUrlMustBeAWebSocketUrl() {
        assertThatThrownBy(() -> new LiveKitProperties("http://lk", null, "k", "s", TTL))
                .hasMessageContaining("ws:// or wss://");
        assertThatThrownBy(() -> new LiveKitProperties("lk.example.test", null, "k", "s", TTL))
                .hasMessageContaining("absolute URL");
        assertThatThrownBy(() -> new LiveKitProperties("ws://lk", "ws://lk", "k", "s", TTL))
                .hasMessageContaining("http:// or https://");
    }

    @Test
    void theTtlMustBePositive() {
        assertThatThrownBy(() -> new LiveKitProperties("ws://lk", null, "k", "s", Duration.ZERO))
                .hasMessageContaining("token-ttl");
    }

    @Test
    void theServerApiUrlDefaultsToTheClientUrlOverHttp() {
        assertThat(new LiveKitProperties("wss://lk.example.test", null, "k", "s", TTL).serverApiUrl())
                .isEqualTo("https://lk.example.test");
        assertThat(new LiveKitProperties("ws://localhost:7880", "", "k", "s", TTL).serverApiUrl())
                .isEqualTo("http://localhost:7880");
        assertThat(new LiveKitProperties("wss://lk.example.test", "http://127.0.0.1:7880", "k", "s", TTL)
                        .serverApiUrl())
                .isEqualTo("http://127.0.0.1:7880");
    }
}
