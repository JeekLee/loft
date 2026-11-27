package com.jeeklee.loft.shared.support.realtime;

/** Implemented by BC API handler beans; registration completes before the endpoint opens. */
@FunctionalInterface
public interface RealtimeRouteRegistrar {
    void register(RealtimeRoutes.Builder routes);
}
