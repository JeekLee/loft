/**
 * The world BC's entry-point module. The world has no REST endpoints yet: its entry point is the WebSocket realtime
 * adapter in {@code runnable:server} ({@code com.jeeklee.loft.api.realtime}, which drives the world actor). This
 * module exists so that {@code runnable:server} gets {@code world-infra} (the Tiled map loader, the identity-backed
 * participant profiles) at runtime only, the same way every {@code <bc>-api} brings its infra (ADR-0011).
 */
@NullMarked
package com.jeeklee.loft.world.api;

import org.jspecify.annotations.NullMarked;
