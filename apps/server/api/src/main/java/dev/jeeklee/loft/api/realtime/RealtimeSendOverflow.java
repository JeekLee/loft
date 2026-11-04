package dev.jeeklee.loft.api.realtime;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * What to do with a socket that exceeded its send limits ({@link RealtimeProperties#sendTimeLimit()}: one send
 * blocked too long, or {@link RealtimeProperties#sendBufferSizeLimit()}: too much queued behind it). Called once
 * per socket, on the thread whose send noticed it; from then on the socket's decorator drops every further message
 * (Spring's {@code ConcurrentWebSocketSessionDecorator}, {@code OverflowStrategy.TERMINATE}).
 *
 * <p>The default ({@link #CLOSE}) closes the socket with {@link CloseStatus#SESSION_NOT_RELIABLE} (4500) off the
 * caller's thread. The client reconnects with backoff and rehydrates from a fresh snapshot, so nothing it missed
 * is lost (loft-realtime: recovery is snapshot, not replay). Declare a bean of this type to replace it — e.g. W5 may
 * mark the socket for a snapshot resend instead.
 */
@FunctionalInterface
public interface RealtimeSendOverflow {

    /** Closes the slow socket; the client reconnects and gets a snapshot. */
    RealtimeSendOverflow CLOSE = (socket, connections) -> connections.close(socket, CloseStatus.SESSION_NOT_RELIABLE);

    void onSendOverflow(WebSocketSession socket, RealtimeConnections connections);
}
