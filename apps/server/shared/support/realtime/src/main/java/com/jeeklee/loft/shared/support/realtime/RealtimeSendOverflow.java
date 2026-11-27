package com.jeeklee.loft.shared.support.realtime;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * What to do with a socket that exceeded its send limits ({@link RealtimeProperties#sendTimeLimit()}: a write in
 * progress took too long, or {@link RealtimeProperties#sendBufferSizeLimit()}: too much queued behind it). Called once
 * per socket, on the thread whose send noticed it.
 *
 * <p><b>Overflow is terminal (Ruling R20).</b> From then on the socket's decorator silently drops every further
 * message (Spring's {@code ConcurrentWebSocketSessionDecorator}, {@code OverflowStrategy.TERMINATE}), a snapshot
 * included. The only valid policies therefore <b>close the socket</b>; one that keeps it open leaves a silent socket
 * that nothing ever closes (its login is still valid, so the sweep keeps it). Implementations may add logging or
 * metrics, or pick the close status, but must close.
 *
 * <p>The default ({@link #CLOSE}) closes with {@link CloseStatus#SESSION_NOT_RELIABLE} (4500, ADR-0004) off the
 * caller's thread; the client reconnects with backoff and rehydrates from a fresh snapshot. Resending a snapshot to a
 * slow client <i>without</i> closing is not done here: W5 checks its own per-socket queue depth before calling {@link
 * RealtimeConnections#send} and sends a snapshot instead of the backlog.
 */
@FunctionalInterface
public interface RealtimeSendOverflow {

    /** Closes the slow socket with 4500; the client reconnects and gets a snapshot. */
    RealtimeSendOverflow CLOSE = (socket, connections) -> connections.close(socket, CloseStatus.SESSION_NOT_RELIABLE);

    /** Must end with {@code connections.close(socket, ...)}: the socket can no longer receive anything. */
    void onSendOverflow(WebSocketSession socket, RealtimeConnections connections);
}
