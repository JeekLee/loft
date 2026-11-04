package dev.jeeklee.loft.api.realtime;

import dev.jeeklee.loft.identity.domain.model.UserId;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * Open {@code /ws} sockets, so they can be closed when what admitted them is gone: the account (deletion closes
 * every socket of the {@link UserId}, all tabs and devices) or the HTTP session (logout closes the sockets opened
 * with that session only). Both close with {@link #UNAUTHENTICATED}. Only sockets bound by {@link
 * RealtimeHandshakeInterceptor} are tracked.
 */
@Slf4j
@Component
public class RealtimeConnections {

    /**
     * Close code for "the login behind this socket is gone" (logout, account deleted). 4401 mirrors HTTP 401 in the
     * application range 4000–4999. The client must not reconnect on it; it re-checks the session instead.
     */
    public static final CloseStatus UNAUTHENTICATED = new CloseStatus(4401, "unauthenticated");

    private final Map<String, WebSocketSession> sockets = new ConcurrentHashMap<>();

    public void add(WebSocketSession session) {
        if (RealtimeSessionAttributes.userId(session) != null) {
            sockets.put(session.getId(), session);
        }
    }

    public void remove(WebSocketSession session) {
        sockets.remove(session.getId());
    }

    /** Number of open sockets of {@code userId}. */
    public long count(UserId userId) {
        return sockets.values().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s)))
                .count();
    }

    public void closeUser(UserId userId) {
        close(sockets.values().stream()
                .filter(s -> userId.equals(RealtimeSessionAttributes.userId(s)))
                .toList());
    }

    public void closeHttpSession(String httpSessionId) {
        close(sockets.values().stream()
                .filter(s -> Objects.equals(httpSessionId, RealtimeSessionAttributes.httpSessionId(s)))
                .toList());
    }

    /**
     * Closes one socket with {@link #UNAUTHENTICATED}. The socket leaves the registry only when it is actually
     * closed ({@link #remove}, from {@code afterConnectionClosed}); if the close fails it stays tracked, so a later
     * revocation can try again.
     */
    public void close(WebSocketSession session) {
        try {
            session.close(UNAUTHENTICATED);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not close realtime session {}", session.getId(), e);
        }
    }

    private void close(List<WebSocketSession> targets) {
        targets.forEach(this::close);
    }
}
