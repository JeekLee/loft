/**
 * The playback BC's entry-point module. Its HTTP endpoints (queue, skip, delay, media URL, the admin's hall
 * playlist) come in M5 P5, behind {@code loft.features.playback}. Until then this module only puts
 * {@code playback-infra} (JPA, YouTube adapters, scheduler, studio adapter, fallback ports) on the runtime classpath
 * of {@code runnable:server}, the way every {@code <bc>-api} brings its infra (ADR-0011).
 */
package com.jeeklee.loft.playback.api;
