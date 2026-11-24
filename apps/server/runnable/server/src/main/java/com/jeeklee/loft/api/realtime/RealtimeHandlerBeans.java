package com.jeeklee.loft.api.realtime;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class RealtimeHandlerBeans {
    @org.springframework.context.annotation.Bean
    RealtimeWebSocketHandler realtimeWebSocketHandler(
            java.time.Clock clock,
            RealtimeConnections connections,
            RealtimeLoginCheck login,
            WorldGateway world,
            PlaybackRequests playback) {
        return new RealtimeWebSocketHandler(clock, connections, login, world, playback::request, playback::margin);
    }
}
