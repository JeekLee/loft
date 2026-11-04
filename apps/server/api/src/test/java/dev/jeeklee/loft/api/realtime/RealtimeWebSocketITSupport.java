package dev.jeeklee.loft.api.realtime;

import java.net.URI;
import java.util.concurrent.TimeUnit;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/** Opens a {@code /ws} connection with an explicit {@code Origin} header (handshake origin tests). */
public final class RealtimeWebSocketITSupport {

    private RealtimeWebSocketITSupport() {}

    public static WebSocketSession connectWithOrigin(int port, String origin) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(origin);
        return new StandardWebSocketClient()
                .execute(new BinaryWebSocketHandler(), headers, URI.create("ws://localhost:" + port + "/ws"))
                .get(5, TimeUnit.SECONDS);
    }
}
