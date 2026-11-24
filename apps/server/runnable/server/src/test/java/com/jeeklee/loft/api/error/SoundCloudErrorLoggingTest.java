package com.jeeklee.loft.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@ExtendWith(OutputCaptureExtension.class)
class SoundCloudErrorLoggingTest {
    @RegisterExtension
    final ErrorLogCapture logs = new ErrorLogCapture();

    @Test
    void malformedOEmbedRetainsOnlyCauseTypeThroughHttpErrorLogging(CapturedOutput output) throws Exception {
        String marker = "privateResponseMarker123";
        String linkMarker = "privateLinkMarker456";
        var upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/oembed", exchange -> {
            byte[] body = ("{\"title\":" + marker + "}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var responseBody = exchange.getResponseBody()) {
                responseBody.write(body);
            }
        });
        upstream.start();
        try {
            URI endpoint =
                    URI.create("http://127.0.0.1:" + upstream.getAddress().getPort() + "/oembed");
            SoundCloudMetadata metadata = metadata(endpoint);
            AbstractException failure = catchThrowableOfType(
                    AbstractException.class,
                    () -> metadata.lookup(SoundCloudUrl.parse("https://soundcloud.com/artist/" + linkMarker)));
            assertThat(failure.errorCode().getCode()).isEqualTo("PLY-015");
            assertThat(failure.getCause()).isNotNull();
            var mvc = MockMvcBuilders.standaloneSetup(new FailureController(failure))
                    .setControllerAdvice(new GlobalExceptionHandler(Clock.systemUTC()))
                    .build();
            mvc.perform(get("/soundcloud-failure"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("PLY-015"));
            String logged = logs.events().stream()
                    .map(event -> event.getFormattedMessage() + ThrowableProxyUtil.asString(event.getThrowableProxy()))
                    .collect(java.util.stream.Collectors.joining("\n"));
            assertThat(logged).contains("JsonParseException").doesNotContain(marker, linkMarker, endpoint.toString());
            assertThat(output.getAll()).doesNotContain(marker, linkMarker, endpoint.toString());
            assertThat(failure.getCause().getCause()).isNull();
        } finally {
            upstream.stop(0);
        }
    }

    // Infra is deliberately runtime-only in the composition root; do not add a compile-time BC edge for this test.
    private static SoundCloudMetadata metadata(URI endpoint) throws Exception {
        Class<?> httpType =
                Class.forName("com.jeeklee.loft.playback.infrastructure.external.soundcloud.SoundCloudHttp");
        var httpConstructor = httpType.getDeclaredConstructor(Duration.class);
        httpConstructor.setAccessible(true);
        Class<?> adapter =
                Class.forName("com.jeeklee.loft.playback.infrastructure.external.soundcloud.OEmbedSoundCloudMetadata");
        var constructor = adapter.getDeclaredConstructor(httpType, URI.class, URI.class);
        constructor.setAccessible(true);
        return (SoundCloudMetadata)
                constructor.newInstance(httpConstructor.newInstance(Duration.ofSeconds(2)), endpoint, endpoint);
    }

    @RestController
    static class FailureController {
        private final AbstractException failure;

        FailureController(AbstractException failure) {
            this.failure = failure;
        }

        @GetMapping("/soundcloud-failure")
        String fail() {
            throw failure;
        }
    }
}
