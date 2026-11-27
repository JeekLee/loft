package com.jeeklee.loft.shared.support.realtime;

import org.springframework.web.socket.server.HandshakeInterceptor;

/** Authentication hook: identity policy and its HTTP error responses belong to the caller. */
public interface RealtimeHandshakePolicy extends HandshakeInterceptor {}
