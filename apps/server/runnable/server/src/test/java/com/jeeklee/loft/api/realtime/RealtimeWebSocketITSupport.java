package com.jeeklee.loft.api.realtime;

import java.net.URI;
import java.util.concurrent.TimeUnit;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * Opens {@code /ws} connections for integration tests. {@code /ws} needs a logged-in, onboarded session (M1), so
 * callers pass the {@code LOFT_SESSION=<value>} cookie pair from {@link com.jeeklee.loft.support.LoftHttp#devLogin}.
 */
public final class RealtimeWebSocketITSupport {

    private RealtimeWebSocketITSupport() {}

    /** With an explicit {@code Origin} header (handshake origin tests). */
    public static WebSocketSession connectWithOrigin(int port, String sessionCookie, String origin) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(origin);
        return connect(port, sessionCookie, headers, new BinaryWebSocketHandler());
    }

    public static WebSocketSession connect(
            int port, String sessionCookie, WebSocketHttpHeaders headers, WebSocketHandler handler) throws Exception {
        headers.add("Cookie", sessionCookie);
        return new StandardWebSocketClient()
                .execute(handler, headers, URI.create("ws://localhost:" + port + "/ws"))
                .get(5, TimeUnit.SECONDS);
    }
}
