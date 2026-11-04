package com.jeeklee.loft.playback.application.service;

/** The playing item and its timing (proto {@code NowPlaying}): position = serverNow − startedAt − delay. */
public record NowPlayingView(ItemView item, long startedAtServerMs, int delayMs) {}
