package com.jeeklee.loft.playback.api.realtime;

import com.jeeklee.loft.playback.application.service.PlaybackRealtimeService;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.shared.support.realtime.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

@Component
@RequiredArgsConstructor
public class PlaybackRequests implements RealtimeRouteRegistrar {
    private final PlaybackRealtimeService playbackRealtimeService;

    @Override
    public void register(RealtimeRoutes.Builder routes) {
        registerRoutes(routes, this::request, this::margin);
    }

    public static void registerRoutes(
            RealtimeRoutes.Builder routes,
            java.util.function.Consumer<WebSocketSession> playback,
            java.util.function.BiConsumer<WebSocketSession, PerformMarginReport> margins) {
        routes.register(ClientMessage.BodyCase.REQUEST_PLAYBACK, (socket, message) -> playback.accept(socket))
                .register(
                        ClientMessage.BodyCase.PERFORM_MARGIN_REPORT,
                        (socket, message) -> margins.accept(socket, message.getPerformMarginReport()));
    }

    public void request(WebSocketSession socket) {
        playbackRealtimeService.request(RealtimeSessionAttributes.userId(socket), socket.getId());
    }

    public void margin(WebSocketSession socket, PerformMarginReport report) {
        playbackRealtimeService.margin(
                RealtimeSessionAttributes.userId(socket),
                socket.getId(),
                report.getItemId(),
                Integer.toUnsignedLong(report.getChunks()),
                Integer.toUnsignedLong(report.getLateChunks()),
                report.getMinMarginMs(),
                report.getP01MarginMs());
    }
}
