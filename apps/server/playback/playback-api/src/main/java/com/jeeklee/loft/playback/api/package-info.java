/**
 * The playback BC's web entry points (M5 P5): a studio's queue, playback state, skip and delay
 * ({@code /api/studios/{studioId}/...}), an uploaded item's media ({@code /api/playback/items/{itemId}/media}) and
 * the hall playlist for admins ({@code /api/admin/hall-playlist}). Every controller here exists only while
 * {@code loft.features.playback} is on ({@link com.jeeklee.loft.playback.api.PlaybackFeature}); otherwise the paths
 * answer 404 like any unknown path. The module also puts {@code playback-infra} on the runtime classpath (ADR-0011).
 */
package com.jeeklee.loft.playback.api;
