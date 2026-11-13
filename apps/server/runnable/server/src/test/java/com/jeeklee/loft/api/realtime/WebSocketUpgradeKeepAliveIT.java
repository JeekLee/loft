package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * A {@code /ws} upgrade sent on a keep-alive connection that already carried other requests (M21 unit R, live row L8).
 * An HTTP client with a connection pool (Node's {@code fetch}/{@code WebSocket}, i.e. undici: the live e2e bots and
 * the load smokes) sends the upgrade on whatever pooled connection is idle. Tomcat counted that request against
 * {@code maxKeepAliveRequests} (default 100): on the connection's last allowed request it answered the upgrade with
 * {@code 101} and <i>both</i> {@code Connection: upgrade} and {@code Connection: close}. A client that reads the
 * combined value ("upgrade, close") rejects the handshake (undici: "Server did not set Connection header to
 * 'upgrade'"), drops the TCP connection before {@code onopen}, and the server logs an abnormal close (1006) at age 0:
 * the socket never joins. Every upgrade must answer one {@code Connection: upgrade}, whichever request of the
 * connection it is.
 */
@IntegrationTest
// /ws needs a logged-in, onboarded session (dev login); same context as OwnStudioRealtimeIT (no extra beans, KI-008).
@ActiveProfiles("e2e")
class WebSocketUpgradeKeepAliveIT {

    @LocalServerPort
    int port;

    @Test
    void anUpgradeOnAFreshConnectionAnswersOneConnectionUpgrade() throws IOException {
        assertUpgradeAsRequest(1);
    }

    /** 100 = Tomcat's default maxKeepAliveRequests, the request it answered with {@code Connection: close}; 250: no lower limit. */
    @ParameterizedTest(name = "upgrade as request #{0} on one keep-alive connection")
    @ValueSource(ints = {2, 99, 100, 250})
    void anUpgradeOnAReusedKeepAliveConnectionAnswersOneConnectionUpgrade(int request) throws IOException {
        assertUpgradeAsRequest(request);
    }

    private void assertUpgradeAsRequest(int request) throws IOException {
        String cookie = new LoftHttp(port).devLogin("keepalive-" + request + "@example.com", "연결" + request);
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(10_000);
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();
            for (int i = 1; i < request; i++) {
                out.write(("GET /actuator/health HTTP/1.1\r\nHost: localhost:" + port + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                out.flush();
                Head head = readHead(in);
                assertThat(head.status()).as("plain request #%d", i).isEqualTo(200);
                skipBody(in, head);
            }
            out.write(("GET /ws HTTP/1.1\r\nHost: localhost:" + port + "\r\nUpgrade: websocket\r\n"
                            + "Connection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n"
                            + "Sec-WebSocket-Version: 13\r\nCookie: " + cookie + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.flush();
            Head upgrade = readHead(in);
            assertThat(upgrade.status()).as("upgrade as request #%d", request).isEqualTo(101);
            // What RFC 6455 clients check (undici compares the combined header value): exactly "upgrade".
            assertThat(String.join(", ", upgrade.values("connection")))
                    .as("Connection of the 101 for request #%d (headers %s)", request, upgrade.lines())
                    .isEqualToIgnoringCase("upgrade");
        }
    }

    private record Head(int status, List<String> lines) {
        List<String> values(String name) {
            List<String> values = new ArrayList<>();
            for (String line : lines.subList(1, lines.size())) {
                int colon = line.indexOf(':');
                if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                    values.add(line.substring(colon + 1).trim());
                }
            }
            return values;
        }
    }

    private static Head readHead(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line = readLine(in); !line.isEmpty(); line = readLine(in)) {
            lines.add(line);
        }
        assertThat(lines).as("a response head").isNotEmpty();
        String statusLine = lines.get(0); // "HTTP/1.1 101 " (Tomcat sends no reason phrase)
        int from = statusLine.indexOf(' ') + 1;
        return new Head(Integer.parseInt(statusLine.substring(from, from + 3)), lines);
    }

    private static void skipBody(InputStream in, Head head) throws IOException {
        List<String> length = head.values("content-length");
        if (!length.isEmpty()) {
            in.readNBytes(Integer.parseInt(length.get(0)));
            return;
        }
        if (head.values("transfer-encoding").stream().anyMatch(v -> v.equalsIgnoreCase("chunked"))) {
            for (int size = chunkSize(readLine(in)); size > 0; size = chunkSize(readLine(in))) {
                in.readNBytes(size);
                readLine(in); // CRLF after the chunk
            }
            for (String trailer = readLine(in); !trailer.isEmpty(); trailer = readLine(in)) {
                // trailers carry nothing this test needs
            }
        }
    }

    private static int chunkSize(String line) {
        int extension = line.indexOf(';');
        return Integer.parseInt((extension < 0 ? line : line.substring(0, extension)).trim(), 16);
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int b = in.read(); b != '\n'; b = in.read()) {
            if (b == -1) {
                throw new IOException("connection closed mid-line");
            }
            if (b != '\r') {
                line.write(b);
            }
        }
        return line.toString(StandardCharsets.US_ASCII);
    }
}
