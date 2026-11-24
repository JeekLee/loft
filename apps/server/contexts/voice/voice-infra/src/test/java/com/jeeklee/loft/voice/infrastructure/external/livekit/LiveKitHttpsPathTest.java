package com.jeeklee.loft.voice.infrastructure.external.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.voice.infrastructure.config.LiveKitProperties;
import io.livekit.server.RoomServiceClient;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.net.ssl.SSLException;
import org.junit.jupiter.api.Test;

/**
 * Production calls LiveKit over https (the wss client URL turned into https, or api-url), a path the plain-http IT
 * does not take (review V4 I1). Without network: the SDK's client is built from the derived https URL and a
 * removeParticipant call runs okhttp's TLS handshake against a local socket that answers in plain text. It must end in
 * an {@link IOException} (counted as failed), never a {@link LinkageError} from a too-old kotlin-stdlib.
 */
class LiveKitHttpsPathTest {

    @Test
    void theServerApiOfAWssUrlIsHttpsAndItsTlsPathFailsAsAnIoException() throws Exception {
        try (ServerSocket plain = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread.ofVirtual().start(() -> answerInPlainText(plain));
            LiveKitProperties properties = new LiveKitProperties(
                    "wss://127.0.0.1:" + plain.getLocalPort(), null, "k", "s", Duration.ofMinutes(10));
            assertThat(properties.serverApiUrl()).isEqualTo("https://127.0.0.1:" + plain.getLocalPort());

            LiveKitRoomAdmin.RoomApi api = LiveKitRoomAdmin.RoomApi.of(RoomServiceClient.create(
                    properties.serverApiUrl(), properties.apiKey(), properties.apiSecret(), false));

            assertThatThrownBy(() -> api.removeParticipant("loft-loft", "someone"))
                    .isInstanceOf(SSLException.class);
        }
    }

    @Test
    void kotlinStdlibIsAtLeastWhatTheLiveKitSdkIsBuiltWith() throws Exception {
        // kotlin.KotlinVersion.CURRENT, read reflectively (the stdlib is not on this module's compile classpath).
        Object current =
                Class.forName("kotlin.KotlinVersion").getField("CURRENT").get(null);
        boolean atLeast = (boolean)
                current.getClass().getMethod("isAtLeast", int.class, int.class).invoke(current, 2, 3);
        assertThat(atLeast)
                .as("kotlin-stdlib %s >= 2.3 (libs.versions.toml kotlin)", current)
                .isTrue();
    }

    private static void answerInPlainText(ServerSocket server) {
        try (Socket socket = server.accept();
                OutputStream out = socket.getOutputStream()) {
            out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            Thread.sleep(500);
        } catch (IOException | InterruptedException e) {
            // The client may already have given up; nothing to assert here.
        }
    }
}
